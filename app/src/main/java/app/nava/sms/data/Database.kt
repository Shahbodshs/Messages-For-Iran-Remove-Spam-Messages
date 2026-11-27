package app.nava.sms.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "message_meta")
data class MessageMeta(@PrimaryKey val id: Long, val signature: String, val spam: Boolean,
    val reason: String, val evidence: String = "", val spamUnread: Boolean = false)
@Entity(tableName = "senders")
data class SenderEntry(@PrimaryKey val key: String, val address: String, val policy: String)
@Entity(tableName = "conversations")
data class ConversationMeta(@PrimaryKey val key: String, val pinned: Boolean = false,
    val archived: Boolean = false, val mutedUntil: Long = 0, val theme: Int = 0, val draft: String = "", val sim: Int = -1)
@Entity(tableName = "incoming")
data class Incoming(@PrimaryKey val token: String, val address: String, val body: String,
    val received: Long, val sent: Long, val subscription: Int, val spam: Boolean,
    val reason: String, val evidence: String, val providerId: Long? = null, val notified: Boolean = false)
@Entity(tableName = "send_parts", primaryKeys = ["messageId", "part"])
data class SendPart(val messageId: Long, val part: Int, val sent: Int = 0, val delivered: Int = 0)
@Entity(tableName = "mms_notices")
data class MmsNotice(@PrimaryKey val token: String, val pdu: ByteArray, val received: Long)

@Dao
interface NavaDao {
    @Query("SELECT * FROM message_meta") suspend fun metadata(): List<MessageMeta>
    @Query("SELECT * FROM message_meta WHERE id=:id") suspend fun metadata(id: Long): MessageMeta?
    @Query("SELECT * FROM message_meta WHERE id IN (:ids)") suspend fun metadataFor(ids: List<Long>): List<MessageMeta>
    @Upsert suspend fun saveMeta(meta: MessageMeta)
    @Upsert suspend fun saveMetas(metas: List<MessageMeta>)
    @Query("DELETE FROM message_meta WHERE id=:id") suspend fun deleteMeta(id: Long)
    @Query("SELECT * FROM senders") fun observeSenders(): Flow<List<SenderEntry>>
    @Query("SELECT * FROM senders WHERE `key`=:key") suspend fun sender(key: String): SenderEntry?
    @Upsert suspend fun saveSender(sender: SenderEntry)
    @Query("DELETE FROM senders WHERE `key`=:key") suspend fun deleteSender(key: String)
    @Query("SELECT * FROM conversations") suspend fun conversations(): List<ConversationMeta>
    @Query("SELECT * FROM conversations WHERE `key`=:key") suspend fun conversation(key: String): ConversationMeta?
    @Upsert suspend fun saveConversation(meta: ConversationMeta)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun journal(item: Incoming): Long
    @Query("SELECT * FROM incoming WHERE token=:token") suspend fun incoming(token: String): Incoming?
    @Query("SELECT * FROM incoming WHERE providerId IS NULL OR notified=0") suspend fun pending(): List<Incoming>
    @Upsert suspend fun saveIncoming(item: Incoming)
    @Query("DELETE FROM incoming WHERE providerId IS NOT NULL AND notified=1 AND received<:before") suspend fun prune(before: Long)
    @Upsert suspend fun savePart(part: SendPart)
    @Query("SELECT * FROM send_parts WHERE messageId=:id") suspend fun parts(id: Long): List<SendPart>
    @Query("DELETE FROM send_parts WHERE messageId=:id") suspend fun deleteParts(id: Long)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun saveMms(notice: MmsNotice)
    @Query("SELECT COUNT(*) FROM mms_notices") fun mmsCount(): Flow<Int>
}

@Database(entities = [MessageMeta::class, SenderEntry::class, ConversationMeta::class,
    Incoming::class, SendPart::class, MmsNotice::class], version = 1, exportSchema = true)
abstract class NavaDatabase : RoomDatabase() { abstract fun dao(): NavaDao }
