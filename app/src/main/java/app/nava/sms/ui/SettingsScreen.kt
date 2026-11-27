package app.nava.sms.ui

import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nava.core.SenderPolicy

@Composable fun SettingsScreen(vm: NavaViewModel,screen: String,requestRole: ()->Unit,requestPermissions: ()->Unit) {
    val s=LocalWords.current; val colors=MaterialTheme.colorScheme; val context=LocalContext.current
    val prefs by vm.preferences.collectAsStateWithLifecycle(); val senders by vm.senders.collectAsStateWithLifecycle()
    val title=when(screen) { "protection"->s("Spam protection","محافظت از هرزنامه");"trusted"->s("Trusted senders","فرستندگان مورد اعتماد");"blocked"->s("Blocked senders","فرستندگان مسدود");"appearance"->s("Appearance","ظاهر");"privacy"->s("Privacy & about","حریم خصوصی و درباره");"notifications"->s("Notifications","اعلان‌ها");else->s("Settings","تنظیمات") }
    var add by remember {mutableStateOf(false)}; var sender by rememberSaveable {mutableStateOf("")}
    if(add) AlertDialog(onDismissRequest={add=false},title={Text(if(screen=="trusted") s("Trust a sender","اعتماد به فرستنده") else s("Block a sender","مسدود کردن فرستنده"))},
        text={Column {Text(s("Use an exact phone number or sender name. This replaces any opposite rule.","شماره یا نام دقیق فرستنده را وارد کنید. قانون مخالف قبلی جایگزین می‌شود."));Spacer(Modifier.height(12.dp));OutlinedTextField(sender,{sender=it},singleLine=true,label={Text(s("Sender","فرستنده"))})}},
        confirmButton={TextButton(enabled=sender.isNotBlank() && sender.length<=64,onClick={
            vm.run {vm.repo.policy(sender.trim(),if(screen=="trusted") SenderPolicy.TRUSTED else SenderPolicy.BLOCKED,moveExisting=screen=="blocked")};add=false;sender=""
        }){Text(s("Save","ذخیره"))}},dismissButton={TextButton(onClick={add=false}){Text(s("Cancel","لغو"))}})
    Column(Modifier.fillMaxSize()) {
        PageBar(title,vm::back)
        Column(Modifier.fillMaxSize().clip(RoundedCornerShape(topStart=30.dp,topEnd=30.dp)).background(colors.surface).verticalScroll(rememberScrollState()).padding(bottom=30.dp)) {
            when(screen) {
                "settings" -> {
                    SettingsRow(Icons.Outlined.Palette,s("Appearance","ظاهر"),s("Theme, colors and language","پوسته، رنگ و زبان")){vm.navigate("appearance")}
                    SettingsRow(Icons.Outlined.Notifications,s("Notifications","اعلان‌ها"),s("Sounds and message previews","صدا و پیش‌نمایش پیام‌ها")){vm.navigate("notifications")}
                    SettingsRow(Icons.Outlined.Shield,s("Spam protection","محافظت از هرزنامه"),s("Quietly filter unwanted messages","فیلتر بی‌صدای پیام‌های ناخواسته")){vm.navigate("protection")}
                    SettingsRow(Icons.Outlined.VerifiedUser,s("Trusted senders","فرستندگان مورد اعتماد"),s("Always allow their messages","همیشه اجازه دریافت پیام")){vm.navigate("trusted")}
                    SettingsRow(Icons.Outlined.Block,s("Blocked senders","فرستندگان مسدود"),s("Send their messages to spam","انتقال پیام‌ها به هرزنامه")){vm.navigate("blocked")}
                    SettingsRow(Icons.Outlined.Lock,s("Privacy & about","حریم خصوصی و درباره"),s("Your messages stay on your phone","پیام‌ها در گوشی شما می‌مانند")){vm.navigate("privacy")}
                    SettingsRow(Icons.Outlined.Sms,s("Default SMS app","برنامه پیامک پیش‌فرض"),if(vm.repo.isDefault()) s("Messages is your default","پیام‌ها برنامه پیش‌فرض شماست") else s("Set up Messages","راه‌اندازی پیام‌ها"),requestRole)
                    SettingsRow(Icons.Outlined.Key,s("Permissions","دسترسی‌ها"),s("SMS, contacts, SIMs and notifications","پیامک، مخاطبین، سیم‌کارت و اعلان‌ها"),requestPermissions)
                }
                "protection" -> {
                    Box(Modifier.padding(24.dp).fillMaxWidth(),contentAlignment=Alignment.Center) {Icon(Icons.Outlined.GppGood,null,Modifier.size(64.dp),tint=colors.primary)}
                    SwitchRow(s("Spam protection","محافظت از هرزنامه"),s("Filter new messages automatically","فیلتر خودکار پیام‌های جدید"),prefs.protection){vm.run {vm.settings.boolean("protection",it)}}
                    Text(s("Authentication messages are protected first. Other unusual senders and promotional messages go straight to Spam & blocked, without a notification.","ابتدا پیام‌های احراز هویت محافظت می‌شوند. فرستندگان غیرمتعارف و پیام‌های تبلیغاتی بدون اعلان به هرزنامه منتقل می‌شوند."),Modifier.padding(24.dp),color=colors.onSurfaceVariant)
                    SettingsRow(Icons.Outlined.VerifiedUser,s("Trusted senders","فرستندگان مورد اعتماد"),s("Bypass automatic filtering","عبور از فیلتر خودکار")){vm.navigate("trusted")}
                    SettingsRow(Icons.Outlined.Block,s("Blocked senders","فرستندگان مسدود"),s("Always blocked, including codes","همیشه مسدود، حتی کدهای تأیید")){vm.navigate("blocked")}
                    SettingsRow(Icons.Outlined.MoveToInbox,s("Review spam","بررسی هرزنامه"),s("Restore a message marked incorrectly","بازیابی پیام اشتباه فیلترشده")){vm.navigate("spam")}
                    Text(s("Existing messages are checked once after setup, including the first launch after updating to this version. Filtered messages stay in Spam and blocked and can be restored. Some legitimate service notices can be filtered by these strict rules; trust their sender to allow them. Turning protection off does not unblock manually blocked senders.","پیام‌های قبلی پس از راه‌اندازی، یا اولین اجرای این نسخه پس از به‌روزرسانی، یک‌بار بررسی می‌شوند. پیام‌های فیلترشده در هرزنامه و مسدودشده‌ها قابل بازیابی هستند. قوانین سخت‌گیرانه ممکن است پیام‌های خدماتی را فیلتر کنند؛ فرستنده را مورد اعتماد قرار دهید. خاموش کردن محافظت، مسدودی دستی را لغو نمی‌کند."),Modifier.padding(24.dp),fontSize=13.sp,color=colors.onSurfaceVariant)
                }
                "trusted","blocked" -> {
                    val policy=if(screen=="trusted") "TRUSTED" else "BLOCKED"
                    Text(s("Rules apply to exact sender identities. Adding a blocked sender also moves their current incoming messages to spam.","قوانین برای هویت دقیق فرستنده اعمال می‌شوند. افزودن فرستنده مسدود، پیام‌های دریافتی فعلی او را هم به هرزنامه منتقل می‌کند."),Modifier.padding(24.dp),color=colors.onSurfaceVariant)
                    FilledTonalButton(onClick={add=true},modifier=Modifier.padding(horizontal=24.dp)) {Icon(Icons.Outlined.Add,null);Spacer(Modifier.width(8.dp));Text(s("Add sender","افزودن فرستنده"))}
                    senders.filter {it.policy==policy}.forEach {entry ->
                        ListItem(headlineContent={Text(entry.address)},leadingContent={Avatar(entry.address,blocked=policy=="BLOCKED")},trailingContent={GlyphButton(Icons.Outlined.Close,s("Remove rule","حذف قانون")){vm.run {vm.repo.policy(entry.address,SenderPolicy.NONE)}}})
                    }
                    if(senders.none {it.policy==policy}) Text(s("No senders added","فرستنده‌ای اضافه نشده است"),Modifier.padding(24.dp),color=colors.onSurfaceVariant)
                }
                "appearance" -> {
                    Text(s("Theme","پوسته"),Modifier.padding(24.dp),color=colors.primary)
                    listOf("system" to s("System default","پیش‌فرض سیستم"),"light" to s("Light","روشن"),"dark" to s("Dark","تیره"),"modern" to s("Modern dark","تیره مدرن"),"gradient" to s("Gradient dark","تیره گرادیانی")).forEach {(value,label)->
                        ChoiceRow(label,prefs.appearance==value){vm.run {vm.settings.string("appearance",value)}}
                    }
                    SwitchRow(s("Dynamic colors","رنگ‌های پویا"),s("Wallpaper colors for system, light and dark themes on Android 12+","رنگ پس‌زمینه برای پوسته‌های سیستم، روشن و تیره در اندروید ۱۲ به بالا"),prefs.dynamic){vm.run {vm.settings.boolean("dynamic",it)}}
                    Text(s("Language","زبان"),Modifier.padding(24.dp),color=colors.primary)
                    listOf("system" to s("System default","پیش‌فرض سیستم"),"en" to "English","fa" to "فارسی").forEach {(value,label)->ChoiceRow(label,prefs.language==value){vm.run {vm.settings.string("language",value)}}}
                }
                "notifications" -> {
                    SwitchRow(s("Message notifications","اعلان پیام‌ها"),s("Notifications for legitimate messages","اعلان برای پیام‌های عادی"),prefs.notifications){vm.run {vm.settings.boolean("notifications",it);if(!it) vm.app.notifications.cancelAll()}}
                    SwitchRow(s("Message previews","پیش‌نمایش پیام‌ها"),s("Show message text in notifications","نمایش متن پیام در اعلان‌ها"),prefs.previews){vm.run {vm.settings.boolean("previews",it);if(!it) vm.app.notifications.cancelAll()}}
                    SettingsRow(Icons.Outlined.VolumeUp,s("Sound & vibration","صدا و لرزش"),s("Manage in Android settings","مدیریت در تنظیمات اندروید")){
                        context.startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,context.packageName).putExtra(Settings.EXTRA_CHANNEL_ID,"messages"))
                    }
                    Text(s("Spam never generates notifications, sound, vibration or badges. Android controls lock-screen visibility and notification permission.","هرزنامه هیچ اعلان، صدا، لرزش یا نشانی ایجاد نمی‌کند. نمایش صفحه قفل و مجوز اعلان در اختیار اندروید است."),Modifier.padding(24.dp),color=colors.onSurfaceVariant)
                }
                "privacy" -> {
                    Text(s("Messages","پیام‌ها"),Modifier.padding(start=24.dp,top=28.dp),fontSize=32.sp)
                    Text(s("A quieter place for your messages.","جایی آرام‌تر برای پیام‌های شما."),Modifier.padding(24.dp),color=colors.onSurfaceVariant)
                    InfoRow(Icons.Outlined.WifiOff,s("Entirely on your phone","کاملاً در گوشی شما"),s("No internet permission, servers, analytics, tracking or external AI.","بدون مجوز اینترنت، سرور، تحلیل‌گر، ردیاب یا هوش مصنوعی خارجی."))
                    InfoRow(Icons.Outlined.Storage,s("Standard SMS storage","ذخیره استاندارد پیامک"),s("Messages remain in Android’s SMS database. Local metadata keeps spam separate. Other SMS apps can still see those messages.","پیام‌ها در پایگاه داده پیامک اندروید می‌مانند. اطلاعات محلی هرزنامه را جدا می‌کند. سایر برنامه‌های پیامک می‌توانند آن‌ها را ببینند."))
                    InfoRow(Icons.Outlined.Sms,s("SMS support","پشتیبانی پیامک"),s("Multipart SMS and dual SIM. MMS transport and RCS are not supported. Received MMS notices are retained locally without downloading attachments.","پیامک چندبخشی و دو سیم‌کارت. انتقال MMS و RCS پشتیبانی نمی‌شوند. اعلان‌های MMS بدون دانلود پیوست محلی نگهداری می‌شوند."))
                    InfoRow(Icons.Outlined.Lock,s("Device protection","محافظت دستگاه"),s("Uses Android’s app sandbox and device storage encryption. Cloud backup is disabled. Reception after restart resumes after first unlock; force-stopped apps cannot receive until reopened.","از فضای خصوصی برنامه و رمزگذاری ذخیره‌سازی اندروید استفاده می‌شود. پشتیبان ابری خاموش است. دریافت پس از راه‌اندازی دوباره به اولین باز کردن قفل نیاز دارد."))
                    Text(s("Version 1.0 · Independent app, not affiliated with Google","نسخه ۱.۰ · برنامه مستقل و بدون وابستگی به گوگل"),Modifier.padding(24.dp),fontSize=12.sp,color=colors.onSurfaceVariant)
                }
            }
        }
    }
}
@Composable fun SettingsRow(icon: ImageVector,title: String,subtitle: String,onClick: ()->Unit) {
    ListItem(headlineContent={Text(title)},supportingContent={Text(subtitle)},leadingContent={Icon(icon,null,tint=MaterialTheme.colorScheme.onSurfaceVariant)},
        trailingContent={Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight,null)},modifier=Modifier.clickable(onClick=onClick).padding(vertical=4.dp))
}
@Composable private fun SwitchRow(title: String,subtitle: String,checked: Boolean,onChange: (Boolean)->Unit) {
    ListItem(headlineContent={Text(title)},supportingContent={Text(subtitle)},trailingContent={Switch(checked,onChange)},modifier=Modifier.padding(vertical=8.dp).clickable {onChange(!checked)})
}
@Composable private fun ChoiceRow(label: String,selected: Boolean,onClick: ()->Unit) {
    ListItem(headlineContent={Text(label)},leadingContent={RadioButton(selected,null)},modifier=Modifier.selectable(selected=selected,role=Role.RadioButton,onClick=onClick))
}
@Composable private fun InfoRow(icon: ImageVector,title: String,text: String) {
    ListItem(headlineContent={Text(title)},supportingContent={Text(text)},leadingContent={Icon(icon,null)},modifier=Modifier.padding(vertical=8.dp))
}
