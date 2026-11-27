package app.nava.sms.data

import app.nava.core.SenderNormalizer
import app.nava.core.PersianText
import java.security.MessageDigest

private val HEX = "0123456789abcdef".toCharArray()
fun digest(value: ByteArray): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(value)
    val chars = CharArray(bytes.size * 2)
    bytes.forEachIndexed { index, byte ->
        val n = byte.toInt() and 0xff
        chars[index * 2] = HEX[n ushr 4]
        chars[index * 2 + 1] = HEX[n and 0xf]
    }
    return String(chars)
}
fun signature(address: String, body: String, date: Long): String = digest("$address\u0000$date\u0000$body".toByteArray())
data class Sms(val id: Long, val address: String, val body: String, val date: Long, val sentDate: Long,
    val type: Int, val read: Boolean, val status: Int, val subscription: Int, val thread: Long,
    val spam: Boolean = false, val reason: String = "", val evidence: String = "", val spamUnread: Boolean = false) {
    val key: String by lazy(LazyThreadSafetyMode.PUBLICATION) { SenderNormalizer.key(address) }
    val incoming get() = type == 1
    val unread get() = if (spam) spamUnread else !read && incoming
    val signature: String by lazy(LazyThreadSafetyMode.PUBLICATION) { signature(address, body, date) }
    val searchBody: String by lazy(LazyThreadSafetyMode.PUBLICATION) { PersianText.normalize(body) }
}
data class Contact(val name: String, val address: String, val photo: String? = null)
data class Conversation(val key: String, val address: String, val name: String, val photo: String?,
    val messages: List<Sms>, val meta: ConversationMeta) {
    val last: Sms by lazy(LazyThreadSafetyMode.PUBLICATION) { messages.maxBy { it.date } }
    val unread: Int by lazy(LazyThreadSafetyMode.PUBLICATION) { messages.count { it.unread } }
    val searchName: String by lazy(LazyThreadSafetyMode.PUBLICATION) { PersianText.normalize("$name $address") }
}
data class Sim(val id: Int, val label: String, val slot: Int = -1)
