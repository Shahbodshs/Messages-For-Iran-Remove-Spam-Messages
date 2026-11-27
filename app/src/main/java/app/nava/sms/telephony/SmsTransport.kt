package app.nava.sms.telephony

import android.Manifest
import android.content.pm.PackageManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.telephony.SmsManager
import app.nava.sms.data.NavaDao
import app.nava.sms.data.SendPart

class SmsTransport(private val context: Context, private val dao: NavaDao) {
    suspend fun send(id: Long, address: String, body: String, subscription: Int) {
        check(context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) { "SMS sending permission is required." }
        val manager = if(Build.VERSION.SDK_INT >= 31) context.getSystemService(SmsManager::class.java).createForSubscriptionId(subscription)
            else @Suppress("DEPRECATION") SmsManager.getSmsManagerForSubscriptionId(subscription)
        val parts = manager.divideMessage(body)
        val sent = arrayListOf<PendingIntent>()
        val delivered = arrayListOf<PendingIntent>()
        parts.indices.forEach { part ->
            dao.savePart(SendPart(id,part))
            sent += callback(id,part,false)
            delivered += callback(id,part,true)
        }
        if(parts.size == 1) manager.sendTextMessage(address,null,body,sent[0],delivered[0])
        else manager.sendMultipartTextMessage(address,null,parts,sent,delivered)
    }
    private fun callback(id: Long, part: Int, delivery: Boolean): PendingIntent {
        val intent = Intent(context, StatusReceiver::class.java)
            .setData(Uri.parse("nava://status/$id/$part/$delivery"))
            .putExtra("id",id).putExtra("part",part).putExtra("delivery",delivery)
        // The modem supplies the delivery PDU through fill-in extras.
        val mutable = if(Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(context,0,intent,PendingIntent.FLAG_UPDATE_CURRENT or mutable)
    }
}
