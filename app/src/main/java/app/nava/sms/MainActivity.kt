package app.nava.sms

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Telephony
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import app.nava.sms.ui.NavaRoot
import app.nava.sms.ui.NavaViewModel

class MainActivity : ComponentActivity() {
    private val vm: NavaViewModel by viewModels()
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.refresh() }
    private val role = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if(vm.repo.isDefault()) requestPermissions() else vm.refresh()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if(savedInstanceState == null) openIntent(intent)
        setContent { NavaRoot(vm,::requestRole,::requestPermissions) }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); openIntent(intent) }
    override fun onResume() { super.onResume(); vm.refresh() }
    private fun openIntent(intent: Intent) {
        val uri = intent.data
        val address = intent.getStringExtra("address") ?: if(intent.action == Intent.ACTION_SENDTO) uri?.schemeSpecificPart?.substringBefore('?') else null
        if(!address.isNullOrBlank()) {
            val body = intent.getStringExtra("sms_body") ?: runCatching { uri?.getQueryParameter("body") }.getOrNull().orEmpty()
            vm.openChat(address,initialDraft=body)
        }
    }
    private fun requestRole() {
        if(vm.repo.isDefault()) { requestPermissions(); return }
        if(Build.VERSION.SDK_INT >= 29) {
            val manager = getSystemService(RoleManager::class.java)
            if(manager.isRoleAvailable(RoleManager.ROLE_SMS)) role.launch(manager.createRequestRoleIntent(RoleManager.ROLE_SMS))
        } else {
            role.launch(Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT).putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME,packageName))
        }
    }
    private fun requestPermissions() {
        val requested = mutableListOf(Manifest.permission.READ_SMS,Manifest.permission.SEND_SMS,
            Manifest.permission.RECEIVE_SMS,Manifest.permission.READ_CONTACTS,Manifest.permission.READ_PHONE_STATE)
        if(Build.VERSION.SDK_INT >= 33) requested += Manifest.permission.POST_NOTIFICATIONS
        permissions.launch(requested.toTypedArray())
    }
}
