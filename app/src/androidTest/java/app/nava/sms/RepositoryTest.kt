package app.nava.sms

import android.app.NotificationManager
import android.content.ContentUris
import android.provider.Telephony
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.nava.core.SenderNormalizer
import app.nava.core.SenderPolicy
import app.nava.sms.data.Incoming
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith

/** Run on a disposable emulator after granting the SMS role. Never run on a personal inbox. */
@RunWith(AndroidJUnit4::class)
class RepositoryTest {
    private val app=ApplicationProvider.getApplicationContext<NavaApp>()
    private val repo get()=app.repository
    private val prefix="nava-test-"
    @Before fun setup()=runBlocking {
        assumeTrue("Grant the SMS role to app.nava.sms before this test",repo.isDefault())
        app.settings.boolean("protection",true)
        repo.policy("50003223",SenderPolicy.NONE)
        app.notifications.cancelAll()
        repo.refresh()
    }
    @After fun cleanup()=runBlocking {
        if(repo.isDefault()) {
            repo.refresh()
            repo.delete(repo.messages.value.filter {it.body.startsWith(prefix)})
            repo.policy("50003223",SenderPolicy.NONE)
        }
    }
    @Test fun sameSenderOtpAndSpamRemainSeparateAndSpamIsSilent()=runBlocking {
        val stamp=System.nanoTime().toString()
        repo.receive("test-spam-$stamp","50003223",prefix+"تخفیف",System.currentTimeMillis(),-1)
        repo.refresh()
        val spam=repo.messages.value.single {it.body==prefix+"تخفیف"}
        assertTrue(spam.spam);assertTrue(spam.read);assertTrue(spam.spamUnread)
        assertFalse(app.getSystemService(NotificationManager::class.java).activeNotifications.any {it.id==spam.thread.toInt()})
        repo.receive("test-code-$stamp","50003223",prefix+"رمز 12345",System.currentTimeMillis(),-1)
        repo.refresh()
        val otp=repo.messages.value.single {it.body==prefix+"رمز 12345"}
        assertFalse(otp.spam)
        assertEquals(spam.key,otp.key)
        repo.refresh()
        assertTrue(repo.messages.value.first {it.id==spam.id}.spam)
        assertFalse(repo.messages.value.first {it.id==otp.id}.spam)
    }
    @Test fun duplicateDeliveryDoesNotCreateAnotherSms()=runBlocking {
        val token="test-duplicate-"+System.nanoTime(); val body=prefix+"duplicate"
        repo.receive(token,"50003223",body,1000,-1)
        repo.receive(token,"50003223",body,1000,-1)
        repo.refresh()
        assertEquals(1,repo.messages.value.count {it.body==body})
    }
    @Test fun senderPolicyIsMutuallyExclusiveAndRestorationDoesNotTouchOtherMessages()=runBlocking {
        repo.policy("50003223",SenderPolicy.BLOCKED)
        repo.policy("50003223",SenderPolicy.TRUSTED)
        assertEquals("TRUSTED",repo.dao.sender(SenderNormalizer.key("50003223"))!!.policy)
        repo.policy("50003223",SenderPolicy.NONE)
        val stamp=System.nanoTime()
        repo.receive("test-restore-$stamp","50003223",prefix+"restore",1000,-1)
        repo.refresh()
        val message=repo.messages.value.single {it.body==prefix+"restore"}
        repo.restore(listOf(message),true)
        assertFalse(repo.messages.value.first {it.id==message.id}.spam)
        assertEquals("TRUSTED",repo.dao.sender(message.key)!!.policy)
    }
    @Test fun interruptedReceiveIsRecoveredWithoutDuplicate()=runBlocking {
        val stamp=System.nanoTime();val body=prefix+"recovery"
        repo.dao.journal(Incoming("test-recover-$stamp","50003223",body,System.currentTimeMillis(),1000,-1,true,"UNCONVENTIONAL_SENDER","STRUCTURE"))
        repo.recover();repo.recover()
        assertEquals(1,repo.messages.value.count {it.body==body})
        assertTrue(repo.messages.value.single {it.body==body}.spam)
    }
    @Test fun priorHistoryIsNotAutomaticallyClassified()=runBlocking {
        val body=prefix+"existing تخفیف"
        val id=ContentUris.parseId(app.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI,android.content.ContentValues().apply {
            put("address","90009284");put("body",body);put("date",System.currentTimeMillis());put("type",1);put("read",1)
        })!!)
        repo.refresh()
        assertFalse(repo.messages.value.single {it.id==id}.spam)
    }
    @Test fun crashAfterProviderInsertIsRecoveredWithoutExposure()=runBlocking {
        val body=prefix+"half-committed";val date=System.currentTimeMillis()
        val token="test-half-"+System.nanoTime()
        repo.dao.journal(Incoming(token,"50003223",body,date,1000,-1,true,"UNCONVENTIONAL_SENDER","STRUCTURE"))
        app.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI,android.content.ContentValues().apply {
            put("address","50003223");put("body",body);put("date",date);put("type",1);put("read",1)
        })
        repo.refresh()
        assertEquals(1,repo.messages.value.count {it.body==body})
        assertTrue(repo.messages.value.single {it.body==body}.spam)
    }
}
