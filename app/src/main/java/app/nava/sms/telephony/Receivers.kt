package app.nava.sms.telephony

import android.app.Service
import android.app.job.*
import android.content.*
import android.os.IBinder
import android.provider.Telephony
import android.telephony.SmsMessage
import androidx.core.app.RemoteInput
import app.nava.core.SenderNormalizer
import app.nava.sms.NavaApp
import app.nava.sms.data.digest
import kotlinx.coroutines.*

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if(intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val pending = goAsync()
        val app = context.applicationContext as NavaApp
        app.scope.launch {
            try {
                val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)
                if(parts.isEmpty()) return@launch
                val sub = (intent.extras?.get("subscription") as? Number)?.toInt() ?: -1
                val address = parts.first().originatingAddress ?: "Unknown"
                val body = parts.joinToString("") { it.messageBody.orEmpty() }
                val pdus = (intent.extras?.get("pdus") as? Array<*>)?.filterIsInstance<ByteArray>().orEmpty()
                val bytes = java.io.ByteArrayOutputStream().apply {
                    write(sub.toString().toByteArray()); pdus.forEach { write(it) }
                    if(pdus.isEmpty()) write("$address|${parts.first().timestampMillis}|$body".toByteArray())
                }.toByteArray()
                app.repository.receive(digest(bytes),address,body,parts.first().timestampMillis,sub)
            } catch(e: Exception) {
                app.repository.error.value = "Incoming message processing needs recovery."
                RecoveryJob.schedule(context)
            } finally { pending.finish() }
        }
    }
}

class StatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // goAsync detaches the receiver's pending result, so capture the modem result first.
        val result = resultCode
        val pending = goAsync()
        val app = context.applicationContext as NavaApp
        app.scope.launch {
            try {
                val pdu = intent.getByteArrayExtra("pdu")
                val deliveryStatus = if(pdu == null) -1 else runCatching {
                    SmsMessage.createFromPdu(pdu,intent.getStringExtra("format") ?: "3gpp").status
                }.getOrDefault(-1)
                app.repository.receipt(intent.getLongExtra("id",-1),intent.getIntExtra("part",0),result,
                    intent.getBooleanExtra("delivery",false),deliveryStatus)
            } finally { pending.finish() }
        }
    }
}

class NotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync(); val app = context.applicationContext as NavaApp
        app.scope.launch {
            try {
                if(!app.repository.isDefault()) return@launch
                val address = intent.getStringExtra("address") ?: return@launch
                if(intent.action == "reply") {
                    val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence("reply")?.toString()
                    if(!text.isNullOrBlank()) app.repository.send(address,text,intent.getIntExtra("sim",-1))
                }
                app.repository.readNormal(SenderNormalizer.key(address))
            } catch(e: Exception) {
                app.notifications.sendFailed(intent.getStringExtra("address").orEmpty())
            } finally { pending.finish() }
        }
    }
}

class MmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if(intent.action != Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION) return
        val data = intent.getByteArrayExtra("data") ?: return
        val pending = goAsync(); val app = context.applicationContext as NavaApp
        app.scope.launch { try { app.repository.saveMms(data) } finally { pending.finish() } }
    }
}

class RecoveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if(intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Telephony.Sms.Intents.ACTION_DEFAULT_SMS_PACKAGE_CHANGED)) return
        val app = context.applicationContext as NavaApp
        if(app.repository.isDefault()) RecoveryJob.schedule(context) else app.notifications.cancelAll()
    }
}

class RecoveryJob : JobService() {
    private var work: Job? = null
    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as NavaApp
        work = app.scope.launch {
            val failed = runCatching { if(app.repository.isDefault()) app.repository.recover() }.isFailure
            jobFinished(params,failed)
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean { work?.cancel(); return true }
    companion object {
        fun schedule(context: Context) {
            context.getSystemService(JobScheduler::class.java).schedule(JobInfo.Builder(40,ComponentName(context,RecoveryJob::class.java))
                .setMinimumLatency(1000).setBackoffCriteria(10000,JobInfo.BACKOFF_POLICY_EXPONENTIAL).build())
        }
    }
}

class RespondService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as NavaApp
        app.scope.launch {
            try {
                val address = intent?.data?.schemeSpecificPart?.substringBefore('?') ?: return@launch
                val body = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return@launch
                app.repository.send(address,body,intent.getIntExtra("subscription",-1))
            } catch(e: Exception) { app.notifications.sendFailed("") }
            finally { stopSelf(startId) }
        }
        return START_NOT_STICKY
    }
}
