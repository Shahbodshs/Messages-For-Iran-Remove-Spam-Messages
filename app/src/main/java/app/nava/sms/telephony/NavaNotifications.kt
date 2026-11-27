package app.nava.sms.telephony

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.*
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import app.nava.sms.MainActivity
import app.nava.sms.R
import app.nava.sms.data.Preferences
import app.nava.sms.data.Sms

class NavaNotifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    fun createChannels() {
        manager.createNotificationChannel(NotificationChannel("messages",context.getString(R.string.message_channel),NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Incoming messages in your inbox"; enableVibration(true); setShowBadge(true)
        })
        manager.createNotificationChannel(NotificationChannel("sending","Sending problems",NotificationManager.IMPORTANCE_DEFAULT).apply { setShowBadge(false) })
    }
    private fun permitted() = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    fun show(m: Sms, name: String, preferences: Preferences) {
        // Defense in depth: no spam notification channel exists.
        if(m.spam || !preferences.notifications || !permitted()) return
        val open = PendingIntent.getActivity(context,m.thread.toInt(),Intent(context,MainActivity::class.java)
            .setData(Uri.parse("nava://conversation/${m.thread}")).putExtra("address",m.address),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = NotificationCompat.Builder(context,"messages").setSmallIcon(R.drawable.ic_message)
            .setContentTitle(name).setContentText(if(preferences.previews) m.body else context.getString(R.string.new_message))
            .setContentIntent(open).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setOnlyAlertOnce(false).setNumber(1)
            .setWhen(m.date).setColor(0xffaec6ff.toInt())
        if(preferences.previews) builder.setStyle(NotificationCompat.MessagingStyle(Person.Builder().setName("You").build())
            .addMessage(m.body,m.date,Person.Builder().setName(name).setKey(m.key).build()))
        val reply = NotificationCompat.Action.Builder(0,context.getString(R.string.reply),action(m,"reply",true))
            .addRemoteInput(RemoteInput.Builder("reply").setLabel(context.getString(R.string.reply)).build())
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY).setAuthenticationRequired(true).build()
        builder.addAction(reply).addAction(NotificationCompat.Action.Builder(0,context.getString(R.string.mark_read),action(m,"read",false))
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ).build())
        manager.notify(m.thread.toInt(),builder.build())
    }
    private fun action(m: Sms, action: String, mutable: Boolean): PendingIntent {
        val flags = if(mutable && Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else if(mutable) 0 else PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context,0,Intent(context,NotificationReceiver::class.java)
            .setAction(action).setData(Uri.parse("nava://notification/${m.thread}/$action"))
            .putExtra("address",m.address).putExtra("sim",m.subscription),PendingIntent.FLAG_UPDATE_CURRENT or flags)
    }
    fun sendFailed(address: String) {
        if(!permitted()) return
        val open = PendingIntent.getActivity(context,99,Intent(context,MainActivity::class.java).putExtra("address",address),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        manager.notify(-99,NotificationCompat.Builder(context,"sending").setSmallIcon(R.drawable.ic_message)
            .setContentTitle("Message not sent").setContentText("Open Messages to check your message and SIM.").setContentIntent(open).setAutoCancel(true).build())
    }
    fun cancel(thread: Long) { manager.cancel(thread.toInt()) }
    fun cancelAll() { manager.cancelAll() }
}
