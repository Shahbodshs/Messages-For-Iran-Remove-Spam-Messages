package app.nava.sms.ui

import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nava.core.*
import app.nava.sms.data.ConversationMeta

@Composable fun DetailsScreen(vm: NavaViewModel,destination: Destination) {
    val s=LocalWords.current; val context=LocalContext.current; val colors=MaterialTheme.colorScheme
    val contacts by vm.repo.contacts.collectAsStateWithLifecycle()
    val metas by vm.repo.conversationMeta.collectAsStateWithLifecycle()
    val senders by vm.senders.collectAsStateWithLifecycle()
    val all by vm.repo.messages.collectAsStateWithLifecycle()
    val key=SenderNormalizer.key(destination.address); val meta=metas[key] ?: ConversationMeta(key)
    val contact=contacts[key]; val blocked=senders.any {it.key==key && it.policy=="BLOCKED"}
    var snooze by remember {mutableStateOf(false)}; var block by remember {mutableStateOf(false)}
    var simChoice by remember {mutableStateOf(false)}; var searching by remember {mutableStateOf(false)}; var query by remember {mutableStateOf("")}
    val sims=remember {vm.repo.sims()}
    val messages=all.filter {it.key==key && it.spam==(destination.folder=="spam")}
    if(snooze) AlertDialog(onDismissRequest={snooze=false},title={Text(s("Snooze chat","بی‌صدا کردن گفتگو"))},text={Column {
        listOf(1L to s("1 hour","۱ ساعت"),8L to s("8 hours","۸ ساعت"),24L to s("24 hours","۲۴ ساعت"),0L to s("Turn on notifications","روشن کردن اعلان‌ها")).forEach { (hours,label) ->
            TextButton(onClick={snooze=false;vm.run {vm.repo.updateConversation(key){it.copy(mutedUntil=if(hours==0L) 0 else System.currentTimeMillis()+hours*3600000)}}}) {Text(label)}
        }
    }},confirmButton={TextButton(onClick={snooze=false}){Text(s("Cancel","لغو"))}})
    if(simChoice) AlertDialog(onDismissRequest={simChoice=false},title={Text(s("Sending with","ارسال با"))},text={Column {
        sims.forEach {sim->TextButton(onClick={simChoice=false;vm.run {vm.repo.updateConversation(key){it.copy(sim=sim.id)}}}) {Text(sim.label)}}
        if(sims.isEmpty()) Text(s("Choose your SMS SIM in Android settings or grant phone permission.","سیم‌کارت پیامک را در تنظیمات اندروید انتخاب کنید یا دسترسی تلفن بدهید."))
    }},confirmButton={TextButton(onClick={simChoice=false}){Text(s("Done","تمام"))}})
    if(block) AlertDialog(onDismissRequest={block=false},title={Text(s("Block sender?","مسدود کردن فرستنده؟"))},text={Text(s("Current incoming messages and future messages will be placed in Spam & blocked. Authentication codes will also be blocked.","پیام‌های دریافتی فعلی و آینده به پوشه هرزنامه منتقل می‌شوند. کدهای تأیید نیز مسدود خواهند شد."))},
        confirmButton={TextButton(onClick={block=false;vm.run {vm.repo.policy(destination.address,SenderPolicy.BLOCKED,true);vm.navigate("spam")}}){Text(s("Block","مسدود کردن"))}},dismissButton={TextButton(onClick={block=false}){Text(s("Cancel","لغو"))}})
    Column(Modifier.fillMaxSize()) {
        if(destination.screen=="theme") {
            PageBar(s("Chat theme","رنگ گفتگو"),vm::back)
            listOf(s("Default blue","آبی پیش‌فرض"),s("Terracotta","سفالی"),s("Forest","جنگلی"),s("Lavender","بنفش")).forEachIndexed { i,label ->
                ListItem(headlineContent={Text(label)},leadingContent={RadioButton(meta.theme==i,onClick={vm.run {vm.repo.updateConversation(key){it.copy(theme=i)}}})},modifier=Modifier.clickable {vm.run {vm.repo.updateConversation(key){it.copy(theme=i)}}})
            }
        } else if(destination.screen=="links") {
            PageBar(s("Links","پیوندها"),vm::back)
            val links=messages.flatMap { Regex("https?://[^\\s<>]+").findAll(it.body).map { match->match.value }.toList() }.distinct()
            if(links.isEmpty()) EmptyState(Icons.Outlined.Link,s("No links yet","پیوندی وجود ندارد"),s("Links shared in this conversation appear here.","پیوندهای این گفتگو اینجا نمایش داده می‌شوند."))
            Column(Modifier.verticalScroll(rememberScrollState())) { links.forEach { link ->
                ListItem(headlineContent={Text(link,color=colors.primary)},leadingContent={Icon(Icons.Outlined.Link,null)},modifier=Modifier.clickable {runCatching {context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(link)))}})
            } }
        } else {
            Row(Modifier.fillMaxWidth()) {GlyphButton(Icons.AutoMirrored.Outlined.ArrowBack,s("Back","بازگشت"),vm::back)}
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=16.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                Spacer(Modifier.height(30.dp))
                Avatar(contact?.name ?: destination.address,contact?.photo,spam=destination.folder=="spam",blocked=blocked,size=88.dp)
                Spacer(Modifier.height(28.dp))
                Text(contact?.name ?: destination.address,fontSize=26.sp,textAlign=TextAlign.Center,style=LocalTextStyle.current.copy(textDirection=TextDirection.ContentOrLtr))
                if(contact!=null) Text(destination.address,color=colors.onSurfaceVariant,modifier=Modifier.padding(top=8.dp))
                Spacer(Modifier.height(30.dp))
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    DetailAction(Icons.Outlined.Call,s("Call","تماس"),Modifier.weight(1f)) { runCatching {context.startActivity(Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",destination.address,null)))} }
                    DetailAction(Icons.Outlined.PersonAdd,s("Add contact","افزودن مخاطب"),Modifier.weight(1f)) { runCatching {context.startActivity(Intent(Intent.ACTION_INSERT,ContactsContract.Contacts.CONTENT_URI).putExtra(ContactsContract.Intents.Insert.PHONE,destination.address))} }
                    DetailAction(Icons.Outlined.Search,s("Search","جستجو"),Modifier.weight(1f)) {searching=!searching}
                }
                if(searching) {
                    OutlinedTextField(query,{query=it},label={Text(s("Search this conversation","جستجو در این گفتگو"))},modifier=Modifier.fillMaxWidth().padding(top=20.dp),singleLine=true)
                    if(query.isNotBlank()) messages.filter { PersianText.normalize(it.body).contains(PersianText.normalize(query)) }.forEach { m ->
                        Text(m.body,Modifier.fillMaxWidth().padding(12.dp),maxLines=5,overflow=TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(28.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(colors.surfaceContainerHigh).padding(18.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text(s("Sending with","ارسال با"),Modifier.weight(1f));TextButton(onClick={simChoice=true}){Icon(Icons.Outlined.SwapVert,null);Spacer(Modifier.width(6.dp));Text(s("Switch","تغییر"))}
                    }
                    Row(Modifier.padding(top=15.dp,bottom=6.dp),verticalAlignment=Alignment.CenterVertically) {Icon(Icons.Outlined.SimCard,null);Text(sims.find {it.id==meta.sim}?.label ?: s("Default SMS SIM","سیم‌کارت پیش‌فرض پیامک"),Modifier.padding(start=18.dp),fontSize=18.sp)}
                }
                Spacer(Modifier.height(8.dp))
                DetailRow(Icons.Outlined.Link,s("Links and more","پیوندها و موارد بیشتر")) {vm.destination.value=destination.copy(screen="links")}
                Spacer(Modifier.height(8.dp))
                DetailRow(Icons.Outlined.Palette,s("Chat theme","رنگ گفتگو")) {vm.destination.value=destination.copy(screen="theme")}
                Spacer(Modifier.height(2.dp))
                DetailRow(Icons.Outlined.Snooze,if(meta.mutedUntil>System.currentTimeMillis()) s("Chat snoozed","گفتگو بی‌صدا است") else s("Snooze chat","بی‌صدا کردن گفتگو")) {snooze=true}
                Spacer(Modifier.height(2.dp))
                DetailRow(Icons.Outlined.Notifications,s("Notifications","اعلان‌ها")) {vm.navigate("notifications")}
                Spacer(Modifier.height(2.dp))
                DetailRow(Icons.Outlined.Block,if(blocked) s("Unblock sender","رفع مسدودی") else s("Block sender","مسدود کردن فرستنده"),danger=true) {
                    if(blocked) vm.run {vm.repo.policy(destination.address,SenderPolicy.NONE)} else block=true
                }
                Spacer(Modifier.height(8.dp))
                DetailRow(Icons.Outlined.VerifiedUser,s("Trust sender","اعتماد به فرستنده")) {vm.run {vm.repo.policy(destination.address,SenderPolicy.TRUSTED);vm.repo.restore(messages.filter {it.spam},true);vm.openChat(destination.address)}}
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
@Composable private fun DetailAction(icon: ImageVector,label: String,modifier: Modifier,onClick: ()->Unit) {
    Column(modifier,horizontalAlignment=Alignment.CenterHorizontally) {
        FilledTonalButton(onClick=onClick,modifier=Modifier.fillMaxWidth().height(58.dp),contentPadding=PaddingValues(0.dp)) {Icon(icon,label,Modifier.size(25.dp))}
        Text(label,fontSize=13.sp,modifier=Modifier.padding(top=8.dp),maxLines=1)
    }
}
@Composable private fun DetailRow(icon: ImageVector,label: String,danger: Boolean=false,onClick: ()->Unit) {
    val colors=MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(colors.surfaceContainerHigh).clickable(onClick=onClick).padding(20.dp),verticalAlignment=Alignment.CenterVertically) {
        Icon(icon,null,tint=if(danger) colors.error else colors.onSurfaceVariant,modifier=Modifier.size(26.dp));Spacer(Modifier.width(20.dp))
        Text(label,Modifier.weight(1f),fontSize=18.sp,color=if(danger) colors.error else colors.onSurface)
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight,null,tint=colors.onSurfaceVariant)
    }
}
