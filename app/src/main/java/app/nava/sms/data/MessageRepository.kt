package app.nava.sms.data

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import app.nava.core.*
import app.nava.sms.NavaApp
import app.nava.sms.telephony.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class HistoryScanPhase { IDLE, SCANNING, COMPLETE, FAILED }
data class HistoryScanProgress(val phase: HistoryScanPhase = HistoryScanPhase.IDLE,
    val checked: Int = 0, val total: Int = 0, val spam: Int = 0)

@OptIn(kotlinx.coroutines.FlowPreview::class)
class MessageRepository(private val app: NavaApp, private val db: NavaDatabase,
    private val settings: SettingsStore, private val notifications: NavaNotifications) {
    val dao = db.dao()
    val messages = MutableStateFlow<List<Sms>>(emptyList())
    val conversationMeta = MutableStateFlow<Map<String, ConversationMeta>>(emptyMap())
    val contacts = MutableStateFlow<Map<String, Contact>>(emptyMap())
    val error = MutableStateFlow<String?>(null)
    val loading = MutableStateFlow(false)
    val historyScan = MutableStateFlow(HistoryScanProgress())
    private val mutex = Mutex()
    private val historyScanMutex = Mutex()
    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val resolver = app.contentResolver
    private val classifier = SpamClassifier()
    val senderEntries = dao.observeSenders()
    init {
        resolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { changes.tryEmit(Unit) }
        })
        app.scope.launch { changes.debounce(180).collect {
            if (messages.subscriptionCount.value > 0 && historyScan.value.phase != HistoryScanPhase.SCANNING) runCatching { refresh() }.onFailure { error.value = it.message }
        } }
    }
    fun permitted(permission: String) = ContextCompat.checkSelfPermission(app, permission) == PackageManager.PERMISSION_GRANTED
    fun isDefault(): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val roles = app.getSystemService(android.app.role.RoleManager::class.java)
            if (roles?.isRoleHeld(android.app.role.RoleManager.ROLE_SMS) == true) return true
        }
        return Telephony.Sms.getDefaultSmsPackage(app) == app.packageName
    }
    private fun requireDefault() { check(isDefault()) { "Set Messages as the default SMS app first." } }
    fun sims(): List<Sim> {
        if(ContextCompat.checkSelfPermission(app, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return emptyList()
        return try {
            app.getSystemService(SubscriptionManager::class.java).activeSubscriptionInfoList.orEmpty()
                .map { Sim(it.subscriptionId, "${it.displayName} · SIM ${it.simSlotIndex + 1}", it.simSlotIndex + 1) }
        } catch(_: SecurityException) { emptyList() }
    }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!permitted(Manifest.permission.READ_SMS)) { messages.value = emptyList(); return@withLock }
            loading.value = true
            try {
                if (isDefault()) recoverLocked()
                // Show a classified recent slice while the full history loads on the IO dispatcher.
                if (messages.value.isEmpty()) loadRecentLocked()
                loadLocked()
            } finally { loading.value = false }
        }
    }
    fun startInitialHistoryScan() {
        // Application scope survives navigation and activity recreation. A process restart resumes
        // from committed per-message metadata until the durable completion flag is written.
        app.scope.launch {
            try { scanHistoryIfNeeded() }
            catch(e: CancellationException) { throw e }
            catch(_: Exception) { error.value = "Could not finish checking old messages. Check SMS access and retry." }
        }
    }
    suspend fun scanHistoryIfNeeded() = withContext(Dispatchers.IO) {
        if(!historyScanMutex.tryLock()) return@withContext
        try {
            if(!permitted(Manifest.permission.READ_SMS) || settings.flow.first().historyScanComplete) return@withContext
            historyScan.value = HistoryScanProgress(HistoryScanPhase.SCANNING)
            // Snapshot only incoming IDs. New deliveries retain their normal receive path; sent,
            // queued and draft messages are never classified by the history scan.
            val ids = mutex.withLock {
                if (isDefault()) recoverLocked()
                val cursor = checkNotNull(resolver.query(Telephony.Sms.CONTENT_URI, arrayOf("_id"),
                    "type=1", null, "_id ASC")) { "SMS database is unavailable. Try again." }
                cursor.use { rows -> buildList { while(rows.moveToNext()) add(rows.getLong(0)) } }
            }
            historyScan.value = HistoryScanProgress(HistoryScanPhase.SCANNING,total=ids.size)
            var checked = 0
            var spam = 0
            val contactCache = mutableMapOf<String, Boolean>()
            ids.chunked(200).forEach { batch ->
                currentCoroutineContext().ensureActive()
                mutex.withLock {
                    val canWriteProvider = isDefault()
                    check(permitted(Manifest.permission.READ_SMS)) { "SMS access is required." }
                    val protection = settings.flow.first().protection
                    val current = query("type=1 AND _id IN (${batch.joinToString(",") { "?" }})",batch.map { it.toString() }.toTypedArray())
                    val existingMetadata = dao.metadataFor(batch).associateBy { it.id }
                    val policies = dao.observeSenders().first().associateBy { it.key }
                    val updates = mutableListOf<MessageMeta>()
                    val providerUpdates = mutableListOf<ContentProviderOperation>()
                    for(m in current) {
                        val old = existingMetadata[m.id]?.takeIf { it.signature == m.signature }
                        val meta = if (old?.reason == "RESTORED" || old?.reason == "MANUAL_BLOCK") old else {
                            val policy = policies[m.key]?.policy?.let { SenderPolicy.valueOf(it) } ?: SenderPolicy.NONE
                            val contact = contactCache.getOrPut(m.key) { isContact(m.address) }
                            val verdict = classifier.classify(m.address,m.body,protection,policy,contact)
                            MessageMeta(m.id,m.signature,verdict.spam,verdict.reason,verdict.evidence,
                                verdict.spam && (old?.spamUnread == true || !m.read))
                        }
                        updates += meta
                        if(meta.spam) {
                            if (canWriteProvider && !m.read) {
                                providerUpdates += ContentProviderOperation.newUpdate(
                                    ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI,m.id))
                                    .withValue("read",1).withValue("seen",1).build()
                            }
                            spam++
                        }
                    }
                    // Commit metadata before touching the provider so interrupted scans can resume.
                    dao.saveMetas(updates)
                    if(providerUpdates.isNotEmpty()) resolver.applyBatch("sms", ArrayList(providerUpdates))
                    val changed = updates.associateBy { it.id }
                    messages.value = messages.value.map { m ->
                        changed[m.id]?.takeIf { it.signature == m.signature }?.let {
                            m.copy(read = if (canWriteProvider && it.spam) true else m.read,
                                spam=it.spam, reason=it.reason, evidence=it.evidence, spamUnread=it.spamUnread)
                        } ?: m
                    }
                    checked += batch.size
                    historyScan.value = HistoryScanProgress(HistoryScanPhase.SCANNING,checked,ids.size,spam)
                }
                // Release the repository between batches so incoming SMS and manual actions work.
                yield()
            }
            mutex.withLock { loadLocked() }
            settings.boolean("history_scan_v5_complete",true)
            historyScan.value = HistoryScanProgress(HistoryScanPhase.COMPLETE,checked,ids.size,spam)
        } catch(e: CancellationException) {
            historyScan.value = historyScan.value.copy(phase=HistoryScanPhase.IDLE)
            throw e
        } catch(e: Exception) {
            historyScan.value = historyScan.value.copy(phase=HistoryScanPhase.FAILED)
            throw e
        } finally { historyScanMutex.unlock() }
    }
    fun dismissHistoryScan() {
        if(historyScan.value.phase != HistoryScanPhase.SCANNING) historyScan.value = HistoryScanProgress()
    }
    suspend fun refreshContacts() = withContext(Dispatchers.IO) {
        if (!permitted(Manifest.permission.READ_CONTACTS)) { contacts.value = emptyMap(); return@withContext }
        val map = mutableMapOf<String, Contact>()
        resolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf("display_name", "data1", "photo_thumb_uri"), null, null, "display_name COLLATE LOCALIZED ASC")?.use { c ->
            while(c.moveToNext()) {
                val address = c.getString(1) ?: continue
                map[SenderNormalizer.key(address)] = Contact(c.getString(0) ?: address, address, c.getString(2))
            }
        }
        contacts.value = map
    }
    private fun query(selection: String? = null, args: Array<String>? = null, maxRows: Int = Int.MAX_VALUE): List<Sms> {
        val out = mutableListOf<Sms>()
        checkNotNull(resolver.query(Telephony.Sms.CONTENT_URI, arrayOf("_id", "address", "body", "date", "date_sent", "type", "read", "status", "sub_id", "thread_id"),
            selection, args, "date DESC, _id DESC")) { "SMS database is unavailable. Try again." }.use { c ->
            while(out.size < maxRows && c.moveToNext()) {
                // Provider drafts are not sent messages and must never be labelled as sent.
                if(c.getInt(5) !in listOf(1,2,4,5,6)) continue
                out += Sms(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getLong(3), c.getLong(4),
                    c.getInt(5), c.getInt(6) != 0, c.getInt(7), c.getInt(8), c.getLong(9))
            }
        }
        return out
    }
    private suspend fun loadRecentLocked() {
        val recent = query(maxRows = 500)
        val meta = recent.map { it.id }.chunked(200)
            .flatMap { dao.metadataFor(it) }.associateBy { it.id }
        conversationMeta.value = dao.conversations().associateBy { it.key }
        messages.value = recent.map { m ->
            meta[m.id]?.takeIf { it.signature == m.signature }?.let {
                m.copy(spam=it.spam, reason=it.reason, evidence=it.evidence, spamUnread=it.spamUnread)
            } ?: m
        }
    }
    private suspend fun loadLocked() {
        val meta = dao.metadata().associateBy { it.id }
        messages.value = query().map { m ->
            val v = meta[m.id]?.takeIf { it.signature == m.signature }
            if(v == null) m else m.copy(spam=v.spam, reason=v.reason, evidence=v.evidence, spamUnread=v.spamUnread)
        }
        conversationMeta.value = dao.conversations().associateBy { it.key }
    }
    suspend fun receive(token: String, address: String, body: String, sent: Long, subscription: Int) = mutex.withLock {
        requireDefault()
        val policy = dao.sender(SenderNormalizer.key(address))?.policy?.let { SenderPolicy.valueOf(it) } ?: SenderPolicy.NONE
        val verdict = classifier.classify(address, body, settings.flow.first().protection, policy, isContact(address))
        // Journal first. Recovery repairs a crash between the two independent databases.
        dao.journal(Incoming(token, address, body, System.currentTimeMillis(), sent, subscription,
            verdict.spam, verdict.reason, verdict.evidence))
        persistLocked(dao.incoming(token)!!)
        if (messages.subscriptionCount.value > 0) loadLocked()
    }
    private suspend fun persistLocked(j: Incoming) {
        if (j.notified && j.providerId != null) return
        var id = j.providerId
        if (id == null) {
            val existing = query("address=? AND body=? AND date=? AND type=1", arrayOf(j.address, j.body, j.received.toString())).firstOrNull()
            id = existing?.id ?: run {
                val values = ContentValues().apply {
                    put("address", j.address); put("body", j.body); put("date", j.received); put("date_sent", j.sent)
                    put("read", if(j.spam) 1 else 0); put("seen", if(j.spam) 1 else 0); put("type", 1)
                    put("sub_id", j.subscription)
                    put("thread_id", Telephony.Threads.getOrCreateThreadId(app, j.address))
                }
                ContentUris.parseId(checkNotNull(resolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)))
            }
            db.withTransaction {
                dao.saveMeta(MessageMeta(id, signature(j.address, j.body, j.received), j.spam, j.reason, j.evidence, j.spam))
                // Remove message contents from the journal after provider persistence; keep dedup token.
                dao.saveIncoming(j.copy(providerId=id, body=""))
            }
        }
        val m = query("_id=?", arrayOf(id.toString())).firstOrNull()
        val meta = dao.metadata(id)
        // Persist the attempt before posting; recovery never replays an already attempted alert.
        dao.saveIncoming((dao.incoming(j.token) ?: j).copy(providerId=id, notified=true))
        if(m != null && meta?.spam == false && !m.read) {
            val conversation = dao.conversation(m.key)
            // A new legitimate reply brings an archived conversation back to the inbox.
            if(conversation?.archived == true) dao.saveConversation(conversation.copy(archived=false))
            if((conversation?.mutedUntil ?: 0) < System.currentTimeMillis()) {
                notifications.show(m, contact(m.address), settings.flow.first())
            }
        }
    }
    private suspend fun recoverLocked() {
        dao.pending().forEach { persistLocked(it) }
        dao.prune(System.currentTimeMillis() - 7 * 86400000L)
    }
    suspend fun recover() = refresh()
    private fun isContact(address: String): Boolean {
        if (!permitted(Manifest.permission.READ_CONTACTS)) return false
        return resolver.query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address)),
            arrayOf(ContactsContract.PhoneLookup._ID), null, null, null)?.use { it.moveToFirst() } ?: false
    }
    private fun contact(address: String): String {
        contacts.value[SenderNormalizer.key(address)]?.name?.let { return it }
        if (!permitted(Manifest.permission.READ_CONTACTS)) return address
        return runCatching {
            resolver.query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address)),
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { c ->
                if(c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: address
    }

    suspend fun send(address: String, body: String, sim: Int): Long = mutex.withLock {
        requireDefault()
        require(SenderNormalizer.canSend(address)) { "Enter a valid phone number or short code." }
        require(body.isNotBlank()) { "Write a message first." }
        check(dao.sender(SenderNormalizer.key(address))?.policy != "BLOCKED") { "Unblock this sender before replying." }
        val normalized = SenderNormalizer.numeric(address)!!
        val chosen = if (sim >= 0 && sim != Int.MAX_VALUE) sim else SubscriptionManager.getDefaultSmsSubscriptionId()
        check(chosen >= 0 && chosen != Int.MAX_VALUE) { "Choose a SIM or set the phone’s default SMS SIM." }
        val now = System.currentTimeMillis()
        val id = ContentUris.parseId(checkNotNull(resolver.insert(Telephony.Sms.CONTENT_URI, ContentValues().apply {
            put("address", normalized); put("body", body); put("date", now); put("read", 1); put("seen", 1)
            put("type", 4); put("status", 32); put("sub_id", chosen)
            put("thread_id", Telephony.Threads.getOrCreateThreadId(app, normalized))
        })))
        try { SmsTransport(app, dao).send(id, normalized, body, chosen) }
        catch(e: Exception) {
            resolver.update(ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, id), ContentValues().apply { put("type",5); put("status",64) }, null, null)
            loadLocked()
            throw IllegalStateException("Message not sent. Check SIM, signal, and SMS permission.", e)
        }
        loadLocked()
        id
    }
    suspend fun receipt(id: Long, part: Int, result: Int, delivered: Boolean, deliveryStatus: Int) = mutex.withLock {
        if(!isDefault()) return@withLock
        val existing = dao.parts(id).firstOrNull { it.part == part } ?: return@withLock
        val updated = if(delivered) {
            when {
                // A confirmed delivery also proves that this part was sent, including when an
                // earlier app version incorrectly stored its sent callback as a failure.
                deliveryStatus in 0..31 -> existing.copy(sent=1, delivered=1)
                existing.delivered == 1 -> existing
                deliveryStatus >= 64 -> existing.copy(delivered=-1)
                else -> existing
            }
        } else {
            when {
                result == android.app.Activity.RESULT_OK -> existing.copy(sent=1)
                existing.sent == 1 || existing.delivered == 1 -> existing
                else -> existing.copy(sent=-1)
            }
        }
        dao.savePart(updated)
        val parts = dao.parts(id)
        val values = ContentValues().apply {
            if(parts.any { it.sent == -1 }) put("type", 5)
            else if(parts.all { it.sent == 1 }) put("type", 2)
            put("status", when {
                parts.any { it.sent == -1 || it.delivered == -1 } -> 64
                parts.all { it.delivered == 1 } -> 0
                else -> 32
            })
        }
        resolver.update(ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI,id), values,null,null)
        loadLocked()
    }
    suspend fun retry(m: Sms) {
        require(m.type == 5)
        send(m.address, m.body, m.subscription)
        delete(listOf(m))
    }
    suspend fun markRead(items: List<Sms>) = mutex.withLock {
        requireDefault()
        items.forEach { m ->
            resolver.update(ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI,m.id), ContentValues().apply { put("read",1); put("seen",1) },null,null)
            dao.metadata(m.id)?.let { dao.saveMeta(it.copy(spamUnread=false)) }
            if(!m.spam) notifications.cancel(m.thread)
        }
        loadLocked()
    }
    suspend fun readNormal(key: String) { refresh(); markRead(messages.value.filter { it.key==key && !it.spam }) }
    suspend fun delete(items: List<Sms>) = mutex.withLock {
        requireDefault()
        items.forEach { m ->
            resolver.delete(ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI,m.id),null,null)
            dao.deleteMeta(m.id); dao.deleteParts(m.id); notifications.cancel(m.thread)
        }
        loadLocked()
    }
    suspend fun restore(items: List<Sms>, trust: Boolean) = mutex.withLock {
        requireDefault()
        items.forEach { m ->
            dao.saveMeta(MessageMeta(m.id,m.signature,false,"RESTORED"))
            resolver.update(ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI,m.id),ContentValues().apply { put("read",1); put("seen",1) },null,null)
            if(trust) dao.saveSender(SenderEntry(m.key,m.address,"TRUSTED"))
        }
        loadLocked()
    }
    suspend fun policy(address: String, policy: SenderPolicy, moveExisting: Boolean = false) = mutex.withLock {
        requireDefault()
        val key = SenderNormalizer.key(address)
        if(policy == SenderPolicy.NONE) dao.deleteSender(key) else dao.saveSender(SenderEntry(key,address,policy.name))
        if(moveExisting && policy == SenderPolicy.BLOCKED) {
            loadLocked()
            messages.value.filter { it.key==key && it.incoming }.forEach { m ->
                dao.saveMeta(MessageMeta(m.id,m.signature,true,"MANUAL_BLOCK",spamUnread=m.unread))
                resolver.update(ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI,m.id),ContentValues().apply { put("read",1); put("seen",1) },null,null)
                notifications.cancel(m.thread)
            }
        }
        loadLocked()
    }
    suspend fun updateConversation(key: String, update: (ConversationMeta) -> ConversationMeta) = mutex.withLock {
        dao.saveConversation(update(dao.conversation(key) ?: ConversationMeta(key)))
        conversationMeta.value = dao.conversations().associateBy { it.key }
    }
    suspend fun saveMms(pdu: ByteArray) { dao.saveMms(MmsNotice(digest(pdu),pdu,System.currentTimeMillis())) }
}
