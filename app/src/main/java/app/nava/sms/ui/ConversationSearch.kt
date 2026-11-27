package app.nava.sms.ui

import app.nava.core.PersianText
import app.nava.sms.data.Conversation
import app.nava.sms.data.Sms
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class MessageSearchResult(val conversation: Conversation, val message: Sms, val folder: String)
data class SearchResults(val contacts: List<Conversation>, val messages: List<MessageSearchResult>)

/** Search inbox and archived conversations, keeping each matching message distinct. */
suspend fun findSearchResults(all: List<Conversation>, text: String): SearchResults {
    val query = PersianText.normalize(text)
    if (query.isEmpty()) return SearchResults(emptyList(), emptyList())
    val context = currentCoroutineContext()
    val contacts = ArrayList<Conversation>()
    val matches = ArrayList<MessageSearchResult>()
    for (conversation in all) {
        context.ensureActive()
        val normal = conversation.messages.filter { !it.spam }
        if (normal.isEmpty()) continue
        val folder = if (conversation.meta.archived) "archive" else "inbox"
        if (conversation.searchName.contains(query)) contacts.add(conversation.copy(messages=normal))
        for (message in normal) {
            context.ensureActive()
            if (message.searchBody.contains(query)) matches.add(MessageSearchResult(conversation, message, folder))
        }
    }
    context.ensureActive()
    return SearchResults(contacts.sortedBy { it.name.lowercase() },
        matches.sortedWith(compareByDescending<MessageSearchResult> { it.message.date }.thenByDescending { it.message.id }))
}

/** Runs on a worker dispatcher. Check cancellation while traversing large histories. */
suspend fun filterConversations(all: List<Conversation>, folder: String, text: String): List<Conversation> {
    val query = PersianText.normalize(text)
    val spam = folder == "spam"
    val context = currentCoroutineContext()
    val result = ArrayList<Conversation>()
    for (conversation in all) {
        context.ensureActive()
        if (!spam && conversation.meta.archived != (folder == "archive")) continue
        val matchingMessages = conversation.messages.filter { it.spam == spam }
        if (matchingMessages.isEmpty()) continue
        if (query.isNotEmpty() && !conversation.searchName.contains(query)) {
            var found = false
            for (message in matchingMessages) {
                context.ensureActive()
                if (message.searchBody.contains(query)) { found = true; break }
            }
            if (!found) continue
        }
        result.add(conversation.copy(messages=matchingMessages))
    }
    context.ensureActive()
    return result.sortedWith(compareByDescending<Conversation> { it.meta.pinned }.thenByDescending { it.last.date })
}
