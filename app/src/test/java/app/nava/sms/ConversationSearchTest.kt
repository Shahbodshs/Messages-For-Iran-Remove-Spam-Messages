package app.nava.sms

import app.nava.sms.data.Conversation
import app.nava.sms.data.ConversationMeta
import app.nava.sms.data.Sms
import app.nava.sms.ui.filterConversations
import app.nava.sms.ui.findSearchResults
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

class ConversationSearchTest {
    private fun conversation(address: String, name: String, body: String, spam: Boolean = false, archived: Boolean = false): Conversation {
        val message = Sms(address.hashCode().toLong(),address,body,10L,0L,1,true,-1,-1,1L,spam)
        return Conversation(message.key,address,name,null,listOf(message),ConversationMeta(message.key,archived=archived))
    }

    @Test fun searchNormalizesPersianAndKeepsFoldersSeparate() = runBlocking {
        val personal = conversation("09121234567","بانک ملت","واریز ۱۲۳۴")
        val spam = conversation("50003223","تبلیغات","تخفیف بانک ملت",spam=true)
        val archived = conversation("09121234568","دوست","پیام ملت",archived=true)
        val all = listOf(personal,spam,archived)
        assertEquals(listOf(personal.key),filterConversations(all,"inbox","بانك ملت").map { it.key })
        assertEquals(listOf(personal.key),filterConversations(all,"inbox","1234").map { it.key })
        assertEquals(listOf(spam.key),filterConversations(all,"spam","ملت").map { it.key })
        assertEquals(listOf(archived.key),filterConversations(all,"archive","ملت").map { it.key })
        assertEquals(listOf(personal.key),filterConversations(all,"inbox","").map { it.key })
    }

    @Test fun cancelledSearchStopsBeforeTraversingHistory() = runBlocking {
        val cancelled = Job().apply { cancel() }
        try {
            withContext(cancelled) { filterConversations(listOf(conversation("09121234567","نام","متن")),"inbox","متن") }
            fail("Cancelled search must stop")
        } catch (_: CancellationException) {
            // Expected: an obsolete search cannot publish results.
        }
    }

    @Test fun searchFindsOldMessageInLargeMixedHistory() = runBlocking {
        val address = "09121234567"
        val messages = (0 until 17000).map { index ->
            Sms(index.toLong(),address,if(index == 16999) "رسید بانک ملت" else "پیام $index",
                index.toLong(),0,1,true,-1,-1,1,spam=index % 2 == 0)
        }
        val thread = Conversation(messages.first().key,address,"دوست",null,messages,ConversationMeta(messages.first().key))
        val matches = filterConversations(listOf(thread),"inbox","بانك ملت")
        assertEquals(1,matches.size)
        assertEquals(8500,matches.single().messages.size)
        assertTrue(matches.single().messages.any { it.body.contains("بانک") })
        assertTrue(filterConversations(listOf(thread),"spam","بانك ملت").isEmpty())
        assertEquals(listOf(16999L),findSearchResults(listOf(thread),"بانك ملت").messages.map { it.message.id })
    }
    @Test fun resultsContainEachMatchingMessageAndItsOriginalConversation() = runBlocking {
        val address="09121234567"
        val messages=listOf(
            Sms(11,address,"ملت قدیمی",1000,0,1,true,-1,-1,1),
            Sms(12,address,"یک پیام دیگر",2000,0,1,true,-1,-1,1),
            Sms(13,address,"ملت جدید",3000,0,1,true,-1,-1,1),
            Sms(14,address,"ملت هرزنامه",4000,0,1,true,-1,-1,1,spam=true))
        val conversation=Conversation(messages.first().key,address,"دوست",null,messages,ConversationMeta(messages.first().key,archived=true))
        val results=findSearchResults(listOf(conversation),"ملت")
        assertEquals(listOf(13L,11L),results.messages.map { it.message.id })
        assertTrue(results.messages.all { it.folder=="archive" && it.message.address==address })
        assertTrue(results.contacts.isEmpty())
    }
}
