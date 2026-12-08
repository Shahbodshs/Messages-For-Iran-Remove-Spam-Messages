package app.nava.sms

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.*
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.Telephony
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.nava.core.*
import app.nava.sms.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowTelephony
import app.nava.sms.telephony.StatusReceiver

/** Real repository + Room + SQLite provider adapter. Does not simulate a carrier/modem. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=NavaApp::class)
class RepositoryContractTest {
    private lateinit var app: NavaApp
    private lateinit var provider: SmsProviderAdapter
    private val repo get()=app.repository
    @Before fun setup()=runBlocking {
        app=ApplicationProvider.getApplicationContext()
        shadowOf(app).grantPermissions(Manifest.permission.READ_SMS,Manifest.permission.SEND_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.POST_NOTIFICATIONS)
        ShadowTelephony.ShadowSms.setDefaultSmsPackage(app.packageName)
        provider=SmsProviderAdapter()
        provider.attachInfo(app,ProviderInfo().apply {authority="sms"})
        ShadowContentResolver.registerProviderInternal("sms",provider)
        ShadowContentResolver.registerProviderInternal("mms-sms",provider)
        app.settings.boolean("protection",true)
        app.settings.boolean("history_scan_v5_complete",false)
        repo.refresh()
    }
    @After fun close() { app.db.close() }
    private suspend fun receive(token: String,body: String,sender: String="50003223"): Sms {
        repo.receive(token,sender,body,123456789,-1);repo.refresh()
        return repo.messages.value.first {it.body==body}
    }
    @Test fun duplicateDeliveryAndMixedConversationStayPartitioned()=runBlocking {
        val spam=receive("a","تخفیف ویژه")
        assertTrue(spam.spam);assertTrue(spam.read);assertTrue(spam.spamUnread)
        assertEquals(0,app.getSystemService(NotificationManager::class.java).activeNotifications.size)
        receive("a","تخفیف ویژه")
        assertEquals(1,repo.messages.value.size)
        val otp=receive("b","رمز ورود 12345")
        assertFalse(otp.spam);assertFalse(otp.read)
        assertEquals(spam.key,otp.key)
        assertEquals(1,repo.messages.value.count {!it.spam && it.unread})
        assertEquals(1,app.getSystemService(NotificationManager::class.java).activeNotifications.size)
    }
    @Test fun crashBetweenProviderAndMetadataCommitIsRecoveredOnce()=runBlocking {
        val j=Incoming("crash","50003223","تخفیف",System.currentTimeMillis(),1000000,-1,true,"UNCONVENTIONAL_SENDER","STRUCTURE")
        repo.dao.journal(j)
        app.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI,ContentValues().apply {
            put("address",j.address);put("body",j.body);put("date",j.received);put("type",1);put("read",1)
        })
        repo.recover();repo.recover()
        assertEquals(1,repo.messages.value.size)
        assertTrue(repo.messages.value.single().spam)
        assertTrue(repo.dao.incoming("crash")!!.notified)
        assertEquals("",repo.dao.incoming("crash")!!.body)
    }
    @Test fun restorationAndMutuallyExclusiveSenderPolicies()=runBlocking {
        val m=receive("restore","تخفیف")
        repo.policy(m.address,SenderPolicy.BLOCKED)
        repo.restore(listOf(m),true)
        assertEquals("TRUSTED",repo.dao.sender(m.key)!!.policy)
        assertFalse(repo.messages.value.single().spam)
        assertTrue(repo.messages.value.single().read)
        assertFalse(receive("trusted","حراج تازه").spam)
        repo.policy(m.address,SenderPolicy.BLOCKED)
        assertTrue(receive("blocked","رمز ورود 12345").spam)
        assertEquals("BLOCKED",repo.dao.sender(m.key)!!.policy)
    }
    @Test fun existingHistoryAndProviderIdReuseAreNotMisclassified()=runBlocking {
        val old=receive("old","تخفیف")
        app.contentResolver.delete(ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI,old.id),null,null)
        app.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI,ContentValues().apply {
            put("_id",old.id);put("address","09121234567");put("body","سلام");put("date",2000000);put("type",1)
        })
        repo.refresh()
        assertFalse(repo.messages.value.single().spam)
        assertEquals("سلام",repo.messages.value.single().body)
    }
    @Test fun multipartCallbacksAggregateAndDuplicatesDoNotUndoSuccess()=runBlocking {
        val id=ContentUris.parseId(app.contentResolver.insert(Telephony.Sms.CONTENT_URI,ContentValues().apply {
            put("address","09121234567");put("body","test");put("date",1);put("type",4);put("status",32)
        })!!)
        repo.dao.savePart(SendPart(id,0));repo.dao.savePart(SendPart(id,1))
        repo.receipt(id,0,Activity.RESULT_OK,false,-1)
        assertEquals(4,repo.messages.value.single().type)
        repo.receipt(id,1,Activity.RESULT_OK,false,-1)
        assertEquals(2,repo.messages.value.single().type)
        repo.receipt(id,0,0,true,0)
        assertEquals(32,repo.messages.value.single().status)
        repo.receipt(id,1,0,true,0)
        assertEquals(0,repo.messages.value.single().status)
        repo.receipt(id,0,1,false,-1)
        assertEquals(2,repo.messages.value.single().type)
    }
    @Test fun confirmedDeliveryRepairsAnEarlierFalseFailure()=runBlocking {
        val id=oldMessage("delivered after failure",type=5)
        repo.dao.savePart(SendPart(id,0,sent=-1))
        repo.receipt(id,0,Activity.RESULT_OK,true,0)
        assertEquals(1,repo.dao.parts(id).single().sent)
        assertEquals(1,repo.dao.parts(id).single().delivered)
        assertEquals(2,repo.messages.value.single().type)
        assertEquals(0,repo.messages.value.single().status)
        repo.receipt(id,0,android.telephony.SmsManager.RESULT_ERROR_NO_SERVICE,false,-1)
        assertEquals(2,repo.messages.value.single().type)
    }
    @Test fun statusReceiverReadsResultBeforeGoingAsync()=runBlocking {
        val id=oldMessage("outgoing",type=4)
        repo.dao.savePart(SendPart(id,0))
        val intent=Intent(app,StatusReceiver::class.java)
            .putExtra("id",id).putExtra("part",0).putExtra("delivery",false)
        app.sendOrderedBroadcast(intent,null,null,null,Activity.RESULT_OK,null,null)
        shadowOf(Looper.getMainLooper()).idle()
        withTimeout(10000) {
            while(repo.dao.parts(id).single().sent == 0) delay(20)
        }
        repo.refresh()
        assertEquals(1,repo.dao.parts(id).single().sent)
        assertEquals(2,repo.messages.value.single().type)
    }
    @Test fun statusReceiverPreservesActualSendFailure()=runBlocking {
        val id=oldMessage("outgoing failure",type=4)
        repo.dao.savePart(SendPart(id,0))
        val intent=Intent(app,StatusReceiver::class.java)
            .putExtra("id",id).putExtra("part",0).putExtra("delivery",false)
        app.sendOrderedBroadcast(intent,null,null,null,android.telephony.SmsManager.RESULT_ERROR_NO_SERVICE,null,null)
        shadowOf(Looper.getMainLooper()).idle()
        withTimeout(10000) {
            while(repo.dao.parts(id).single().sent == 0) delay(20)
        }
        repo.refresh()
        assertEquals(-1,repo.dao.parts(id).single().sent)
        assertEquals(5,repo.messages.value.single().type)
    }
    @Test fun archivedAndPinnedMetadataSurvivesRefresh()=runBlocking {
        val m=receive("normal","سلام","09121234567")
        repo.updateConversation(m.key){it.copy(archived=true,pinned=true,draft="draft")}
        repo.refresh()
        val meta=repo.conversationMeta.value[m.key]!!
        assertTrue(meta.archived);assertTrue(meta.pinned);assertEquals("draft",meta.draft)
        repo.delete(listOf(m));assertTrue(repo.messages.value.isEmpty())
    }
    @Test fun systemDraftsAreNeverShownAsSentMessages()=runBlocking {
        app.contentResolver.insert(Telephony.Sms.CONTENT_URI,ContentValues().apply {
            put("address","09121234567");put("body","unsent draft");put("date",1);put("type",3)
        })
        repo.refresh();assertTrue(repo.messages.value.isEmpty())
    }
    @Test fun newLegitimateMessageUnarchivesButSpamDoesNot()=runBlocking {
        val m=receive("start","سلام","09121234567")
        repo.updateConversation(m.key){it.copy(archived=true)}
        receive("promo","فروش ویژه","09121234567")
        assertTrue(repo.conversationMeta.value[m.key]!!.archived)
        receive("reply","سلام دوباره","09121234567")
        assertFalse(repo.conversationMeta.value[m.key]!!.archived)
    }
    private fun oldMessage(body: String,address: String="09121234567",type: Int=1,read: Boolean=false): Long =
        ContentUris.parseId(app.contentResolver.insert(Telephony.Sms.CONTENT_URI,ContentValues().apply {
            put("address",address);put("body",body);put("date",2000000);put("type",type);put("read",if(read) 1 else 0)
        })!!)

    @Test fun initialRefreshShowsClassifiedRecentMessagesBeforeFullHistory()=runBlocking {
        repeat(550) { oldMessage("message $it") }
        val latest = oldMessage("تخفیف ویژه", "50003223")
        val original = Sms(latest,"50003223","تخفیف ویژه",2000000,0,1,false,-1,-1,1)
        repo.dao.saveMeta(MessageMeta(latest,original.signature,true,"PROMOTIONAL_CONTENT",spamUnread=true))
        val snapshots = mutableListOf<List<Sms>>()
        val collector = launch(Dispatchers.Unconfined, start=CoroutineStart.UNDISPATCHED) { repo.messages.collect { snapshots.add(it) } }
        repo.refresh()
        collector.cancel()
        val preview = snapshots.first { it.size == 500 }
        assertTrue(preview.first { it.id == latest }.spam)
        assertEquals(551,repo.messages.value.size)
        assertTrue(repo.messages.value.first { it.id == latest }.spam)
        assertFalse(repo.loading.value)
    }
    @Test fun signatureHexRemainsCompatibleWithExistingMetadata() {
        val value = "پیام test".toByteArray(Charsets.UTF_8)
        val expected = java.security.MessageDigest.getInstance("SHA-256").digest(value)
            .joinToString("") { "%02x".format(it) }
        assertEquals(expected,digest(value))
    }

    @Test fun firstSetupScansIncomingHistorySilentlyAndPreservesOtherMessages()=runBlocking {
        val promo=oldMessage("فروش ویژه با تخفیف")
        val otp=oldMessage("رمز ورود 12345")
        val normal=oldMessage("سلام، فردا می‌بینمت")
        val shortCode=oldMessage("خبر تازه","50003223")
        val readPromo=oldMessage("حراج و تخفیف",read=true)
        val sent=oldMessage("تخفیف ویژه",type=2)
        val queued=oldMessage("تخفیف ویژه",type=4)
        oldMessage("تخفیف ویژه",type=3)
        repo.scanHistoryIfNeeded()
        val rows=repo.messages.value.associateBy {it.id}
        assertTrue(rows[promo]!!.spam);assertTrue(rows[promo]!!.read);assertTrue(rows[promo]!!.spamUnread)
        assertFalse(rows[otp]!!.spam);assertFalse(rows[otp]!!.read)
        assertFalse(rows[normal]!!.spam);assertFalse(rows[normal]!!.read)
        assertTrue(rows[shortCode]!!.spam)
        assertTrue(rows[readPromo]!!.spam);assertFalse(rows[readPromo]!!.spamUnread)
        assertFalse(rows[sent]!!.spam);assertEquals(2,rows[sent]!!.type)
        assertFalse(rows[queued]!!.spam);assertEquals(4,rows[queued]!!.type)
        assertEquals(7,rows.size)
        assertEquals(8,app.contentResolver.query(Telephony.Sms.CONTENT_URI,arrayOf("_id"),null,null,null)!!.use {it.count})
        assertEquals(HistoryScanProgress(HistoryScanPhase.COMPLETE,5,5,3),repo.historyScan.value)
        assertTrue(app.settings.flow.first().historyScanComplete)
        assertEquals(0,app.getSystemService(NotificationManager::class.java).activeNotifications.size)
    }
    @Test fun updatedHistoryScanRestoresPreviouslyFilteredServiceMessages()=runBlocking {
        val service=oldMessage("درخواست شما تایید شد لغو11","50003223",read=true)
        val promo=oldMessage("فروش ویژه لغو11","50003224",read=true)
        repo.refresh()
        val before=repo.messages.value.associateBy { it.id }
        repo.dao.saveMeta(MessageMeta(service,before[service]!!.signature,true,"PROMOTIONAL_CONTENT","لغو11",true))
        repo.dao.saveMeta(MessageMeta(promo,before[promo]!!.signature,true,"PROMOTIONAL_CONTENT","لغو11",true))
        app.settings.boolean("history_scan_v4_complete",true)
        repo.scanHistoryIfNeeded()
        val rows=repo.messages.value.associateBy { it.id }
        assertFalse(rows[service]!!.spam)
        assertTrue(rows[promo]!!.spam)
        assertTrue(app.settings.flow.first().historyScanComplete)
    }
    @Test fun historyScanHonorsSenderRulesAndRestorationAndRejectsRecycledMetadata()=runBlocking {
        val blocked=oldMessage("رمز ورود 12345","09121111111")
        val trusted=oldMessage("تخفیف ویژه","50003223")
        val restored=oldMessage("حراج ویژه")
        val recycled=oldMessage("سلام دوباره")
        repo.dao.saveSender(SenderEntry(SenderNormalizer.key("09121111111"),"09121111111","BLOCKED"))
        repo.dao.saveSender(SenderEntry(SenderNormalizer.key("50003223"),"50003223","TRUSTED"))
        repo.refresh()
        repo.restore(listOf(repo.messages.value.first {it.id==restored}),false)
        repo.dao.saveMeta(MessageMeta(recycled,"stale-signature",true,"MANUAL_BLOCK"))
        repo.scanHistoryIfNeeded()
        val rows=repo.messages.value.associateBy {it.id}
        assertTrue(rows[blocked]!!.spam)
        assertFalse(rows[trusted]!!.spam)
        assertFalse(rows[restored]!!.spam);assertEquals("RESTORED",rows[restored]!!.reason)
        assertFalse(rows[recycled]!!.spam);assertEquals("NORMAL",rows[recycled]!!.reason)
    }
    @Test fun historyScanCompletionSurvivesRepositoryRecreationAndDoesNotRescan()=runBlocking {
        val id=oldMessage("تخفیف ویژه")
        repo.scanHistoryIfNeeded()
        repo.restore(listOf(repo.messages.value.first {it.id==id}),false)
        val afterSetup=oldMessage("حراج تازه")
        val reopened=MessageRepository(app,app.db,app.settings,app.notifications)
        reopened.scanHistoryIfNeeded();reopened.refresh()
        assertFalse(reopened.messages.value.first {it.id==id}.spam)
        assertNull(reopened.dao.metadata(afterSetup))
        assertTrue(app.settings.flow.first().historyScanComplete)
    }
    @Test fun interruptedHistoryScanRepairsProviderFlagsWithoutLosingUnreadStatus()=runBlocking {
        val id=oldMessage("تخفیف ویژه")
        provider.failNextUpdate=true
        try {repo.scanHistoryIfNeeded();fail("Expected interrupted provider update")}
        catch(_: SecurityException) { }
        assertFalse(app.settings.flow.first().historyScanComplete)
        assertEquals(HistoryScanPhase.FAILED,repo.historyScan.value.phase)
        assertTrue(repo.dao.metadata(id)!!.spamUnread)
        val reopened=MessageRepository(app,app.db,app.settings,app.notifications)
        reopened.scanHistoryIfNeeded()
        assertEquals(1,reopened.messages.value.size)
        assertTrue(reopened.messages.value.single().read)
        assertTrue(reopened.messages.value.single().spamUnread)
        assertTrue(app.settings.flow.first().historyScanComplete)
        assertEquals(0,app.getSystemService(NotificationManager::class.java).activeNotifications.size)
    }
    @Test fun historyScanUsesReadAccessWhenDefaultLookupFails()=runBlocking {
        oldMessage("با ۷۰٪ تخفیف، اولین اشتراک فیلم‌نت رو بخر!", "+9890007185")
        oldMessage("آیفون۱۷پرومکس و PS5 به همراه کد تخفیف", "+9810000951951")
        oldMessage("⚫فرایدی زاگرس 50٪+10٪🎁", "+989998622886")
        oldMessage("هر ساعت 1 کالا فقط 1 تومن! ارسال رایگان", "+9890000796")
        ShadowTelephony.ShadowSms.setDefaultSmsPackage("another.app")
        shadowOf(app).denyPermissions(Manifest.permission.READ_SMS)
        repo.scanHistoryIfNeeded()
        assertFalse(app.settings.flow.first().historyScanComplete);assertTrue(repo.dao.metadata().isEmpty())
        shadowOf(app).grantPermissions(Manifest.permission.READ_SMS)
        repo.scanHistoryIfNeeded()
        assertTrue(app.settings.flow.first().historyScanComplete)
        assertEquals(4,repo.messages.value.size)
        assertEquals(3,repo.messages.value.count { it.spam && !it.read })
        assertFalse(repo.messages.value.first { it.body.contains("ارسال") }.spam)
    }
    @Test fun historyScanRespectsDisabledProtectionAndManualBlocks()=runBlocking {
        val allowed=oldMessage("تخفیف ویژه","50003223")
        val blocked=oldMessage("رمز ورود 12345","09121111111")
        repo.dao.saveSender(SenderEntry(SenderNormalizer.key("09121111111"),"09121111111","BLOCKED"))
        app.settings.boolean("protection",false)
        repo.scanHistoryIfNeeded()
        assertFalse(repo.messages.value.first {it.id==allowed}.spam)
        assertTrue(repo.messages.value.first {it.id==blocked}.spam)
    }
    @Test fun historyScanProcessesMultipleBatchesAndPreservesConversationSettings()=runBlocking {
        repeat(125) {oldMessage(if(it%2==0) "تخفیف ویژه $it" else "رمز ورود $it")}
        val key=SenderNormalizer.key("09121234567")
        repo.updateConversation(key) {it.copy(archived=true,pinned=true,draft="unfinished")}
        repo.scanHistoryIfNeeded()
        assertEquals(125,repo.messages.value.size)
        assertEquals(63,repo.messages.value.count {it.spam})
        assertEquals(62,repo.messages.value.count {!it.spam && !it.read})
        assertEquals(HistoryScanProgress(HistoryScanPhase.COMPLETE,125,125,63),repo.historyScan.value)
        assertTrue(repo.conversationMeta.value[key]!!.archived)
        assertTrue(repo.conversationMeta.value[key]!!.pinned)
        assertEquals("unfinished",repo.conversationMeta.value[key]!!.draft)
    }
}

private class SmsProviderAdapter : ContentProvider() {
    private lateinit var database: SQLiteDatabase
    private val threads=mutableMapOf<String,Long>()
    var failNextUpdate=false
    override fun onCreate(): Boolean {
        database=SQLiteDatabase.create(null)
        database.execSQL("CREATE TABLE sms (_id INTEGER PRIMARY KEY AUTOINCREMENT,address TEXT,body TEXT,date INTEGER DEFAULT 0,date_sent INTEGER DEFAULT 0,type INTEGER DEFAULT 1,read INTEGER DEFAULT 0,seen INTEGER DEFAULT 0,status INTEGER DEFAULT -1,sub_id INTEGER DEFAULT -1,thread_id INTEGER DEFAULT 1)")
        return true
    }
    override fun query(uri: Uri,projection: Array<out String>?,selection: String?,selectionArgs: Array<out String>?,sortOrder: String?): Cursor {
        if(uri.authority=="mms-sms") {
            val key=SenderNormalizer.key(uri.getQueryParameter("recipient").orEmpty())
            val id=threads.getOrPut(key){threads.size.toLong()+1}
            return MatrixCursor(arrayOf("_id")).apply {addRow(arrayOf(id))}
        }
        return database.query("sms",projection,selection,selectionArgs,null,null,sortOrder)
    }
    override fun insert(uri: Uri,values: ContentValues?): Uri = ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI,database.insertOrThrow("sms",null,values))
    override fun update(uri: Uri,values: ContentValues?,selection: String?,selectionArgs: Array<out String>?): Int {
        if(failNextUpdate) {failNextUpdate=false;throw SecurityException("Simulated interrupted SMS update")}
        return database.update("sms",values,"_id=?",arrayOf(ContentUris.parseId(uri).toString()))
    }
    override fun delete(uri: Uri,selection: String?,selectionArgs: Array<out String>?): Int = database.delete("sms","_id=?",arrayOf(ContentUris.parseId(uri).toString()))
    override fun getType(uri: Uri)="vnd.android.cursor.dir/sms"
}
