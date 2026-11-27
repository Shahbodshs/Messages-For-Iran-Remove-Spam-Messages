package app.nava.sms

import android.app.Application
import androidx.room.Room
import app.nava.sms.data.*
import app.nava.sms.telephony.*
import kotlinx.coroutines.*

class NavaApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val db by lazy { Room.databaseBuilder(this, NavaDatabase::class.java, "nava.db").build() }
    val settings by lazy { SettingsStore(this) }
    val notifications by lazy { NavaNotifications(this) }
    val repository by lazy { MessageRepository(this, db, settings, notifications) }
    override fun onCreate() { super.onCreate(); notifications.createChannels() }
}
