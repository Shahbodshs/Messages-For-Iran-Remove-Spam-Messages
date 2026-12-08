package app.nava.sms.ui

import android.content.Intent
import android.net.Uri
import android.telephony.SubscriptionManager
import android.util.Patterns
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nava.core.*
import app.nava.sms.data.*
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ComposeScreen(vm: NavaViewModel) {
    val s=LocalWords.current; var query by rememberSaveable { mutableStateOf("") }
    val contacts by vm.repo.contacts.collectAsStateWithLifecycle()
    val filtered=contacts.values.distinctBy { it.address }.filter { it.name.contains(query,true) || it.address.contains(query) }
    Column(Modifier.fillMaxSize()) {
        PageBar(s("New conversation","گفتگوی جدید"),vm::back)
        OutlinedTextField(query,{query=it},Modifier.fillMaxWidth().padding(16.dp),label={Text(s("To","گیرنده"))},
            placeholder={Text(s("Name or phone number","نام یا شماره تلفن"))},singleLine=true,shape=RoundedCornerShape(28.dp),
            trailingIcon={if(SenderNormalizer.canSend(query)) GlyphButton(Icons.AutoMirrored.Outlined.ArrowForward,s("Continue","ادامه")) { vm.openChat(query) }})
        if(SenderNormalizer.canSend(query)) ListItem(headlineContent={Text(s("Message $query","ارسال پیام به $query"))},
            leadingContent={Avatar(query)},modifier=Modifier.clickable { vm.openChat(query) },colors=ListItemDefaults.colors(containerColor=MaterialTheme.colorScheme.background))
        Text(s("Contacts","مخاطبین"),Modifier.padding(24.dp),color=MaterialTheme.colorScheme.primary)
        if(filtered.isEmpty()) EmptyState(Icons.Outlined.Contacts,s("Enter a phone number","شماره تلفن را وارد کنید"),s("Contact access is optional. You can message any number.","دسترسی به مخاطبین اختیاری است. می‌توانید به هر شماره‌ای پیام بدهید."))
        LazyColumn {
            items(filtered,key={it.address}) { c ->
                ListItem(headlineContent={Text(c.name)},supportingContent={Text(c.address)},leadingContent={Avatar(c.name,c.photo)},
                    modifier=Modifier.clickable { vm.openChat(c.address) },colors=ListItemDefaults.colors(containerColor=MaterialTheme.colorScheme.background))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class,ExperimentalFoundationApi::class)
@Composable fun ChatScreen(vm: NavaViewModel,destination: Destination) {
    val s=LocalWords.current; val context=LocalContext.current; val clipboard=LocalClipboardManager.current
    val all by vm.repo.messages.collectAsStateWithLifecycle()
    val metas by vm.repo.conversationMeta.collectAsStateWithLifecycle()
    val contacts by vm.repo.contacts.collectAsStateWithLifecycle()
    val draft by vm.draft.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val loading by vm.repo.loading.collectAsStateWithLifecycle()
    val address=destination.address; val key=SenderNormalizer.key(address); val spam=destination.folder=="spam"
    val items=remember(all,key,spam) {
        all.filter { it.key==key && it.spam==spam }.sortedWith(compareBy<Sms> {it.date}.thenBy {it.id})
    }
    val reversedItems=remember(items) { items.asReversed() }
    val targetIndex=remember(reversedItems,destination.targetMessageId) {
        reversedItems.indexOfFirst { it.id==destination.targetMessageId }
    }
    val contact=contacts[key]; val meta=metas[key] ?: ConversationMeta(key)
    val sims=remember { vm.repo.sims() }
    var sim by rememberSaveable(address) {
        mutableIntStateOf(meta.sim.takeIf { n -> sims.any { it.id==n } }
            ?: SubscriptionManager.getDefaultSmsSubscriptionId().takeIf { n -> sims.any { it.id==n } }
            ?: sims.singleOrNull()?.id ?: -1)
    }
    LaunchedEffect(meta.sim,sims) { if(sims.any { it.id==meta.sim }) sim=meta.sim }
    var menu by remember { mutableStateOf(false) }
    var selection by remember(address) { mutableStateOf(setOf<Long>()) }
    var delete by remember { mutableStateOf(false) }
    var block by remember { mutableStateOf(false) }
    val chosen=remember(items,selection) { items.filter { it.id in selection } }
    val unread=remember(items) { items.filter { it.unread } }
    val unreadIds=remember(unread) { unread.map { it.id } }
    // Preserve the unread boundary before marking messages read.
    val list=remember(address,destination.folder,destination.targetMessageId) {
        LazyListState(firstVisibleItemIndex=targetIndex.coerceAtLeast(0))
    }
    var firstUnreadId by remember(address,destination.folder,destination.targetMessageId) { mutableStateOf<Long?>(null) }
    var boundaryCaptured by remember(address,destination.folder,destination.targetMessageId) { mutableStateOf(false) }
    var targetLocated by remember(address,destination.folder,destination.targetMessageId) {
        mutableStateOf(destination.targetMessageId==null || targetIndex>=0)
    }
    var previousLatest by remember(address,destination.folder) { mutableStateOf<Long?>(null) }
    val imeVisible=WindowInsets.ime.getBottom(LocalDensity.current)>0
    val colors=MaterialTheme.colorScheme
    val bubbleColors=listOf(colors.primaryContainer,Color(0xFF6B3730),Color(0xFF345745),Color(0xFF59466C))
    val outgoing=if(meta.theme==0) colors.primaryContainer else bubbleColors[meta.theme.coerceIn(0,3)]
    LaunchedEffect(items,loading) {
        if(!boundaryCaptured && !loading && items.isNotEmpty()) {
            val boundary=items.firstOrNull { it.unread }?.id
            val initialId=destination.targetMessageId ?: boundary
            val index=reversedItems.indexOfFirst { it.id==initialId }
            if(index>=0) {
                list.scrollToItem(index)
                // Reverse layout anchors an item at the bottom. Move the unread boundary up
                // so newer messages are visible below it, without an animated jump.
                if(destination.targetMessageId==null && boundary!=null) {
                    list.scrollBy(-list.layoutInfo.viewportSize.height * .65f)
                }
            }
            firstUnreadId=boundary
            boundaryCaptured=true
        }
    }
    LaunchedEffect(destination.targetMessageId,targetIndex,boundaryCaptured) {
        if(boundaryCaptured && !targetLocated && destination.targetMessageId!=null && targetIndex>=0) {
            list.scrollToItem(targetIndex)
            targetLocated=true
        }
    }
    LaunchedEffect(reversedItems.firstOrNull()?.id) {
        val latest=reversedItems.firstOrNull()?.id
        if(boundaryCaptured && destination.targetMessageId==null && previousLatest!=null && latest!=null && latest!=previousLatest && list.firstVisibleItemIndex<=1) {
            list.scrollToItem(0)
        }
        previousLatest=latest
    }
    LaunchedEffect(imeVisible) {
        if(imeVisible && boundaryCaptured && destination.targetMessageId==null && list.firstVisibleItemIndex==0) list.scrollToItem(0)
    }
    LaunchedEffect(unreadIds,boundaryCaptured) { if(boundaryCaptured && unread.isNotEmpty() && vm.repo.isDefault()) vm.run { vm.repo.markRead(unread) } }
    LaunchedEffect(draft) { delay(450); vm.saveDraft() }
    if(delete) ConfirmDelete(chosen.size,{delete=false}) { vm.run { vm.repo.delete(chosen) }; delete=false; selection=emptySet() }
    if(block) AlertDialog(onDismissRequest={block=false},title={Text(s("Block $address?","مسدود کردن $address؟"))},
        text={Text(s("Incoming messages from this sender will move to Spam & blocked. Future messages will be silent, including codes.","پیام‌های دریافتی این فرستنده به هرزنامه منتقل می‌شوند. پیام‌های بعدی، حتی کدها، بی‌صدا خواهند بود."))},
        confirmButton={TextButton(onClick={block=false;vm.run { vm.repo.policy(address,SenderPolicy.BLOCKED,true); vm.navigate("spam") }}){Text(s("Block","مسدود کردن"))}},
        dismissButton={TextButton(onClick={block=false}){Text(s("Cancel","لغو"))}})
    Column(Modifier.fillMaxSize()) {
        if(selection.isNotEmpty()) PageBar(selection.size.toString(),{selection=emptySet()}) {
            GlyphButton(Icons.Outlined.ContentCopy,s("Copy","کپی")) { clipboard.setText(AnnotatedString(chosen.joinToString("\n") { it.body }));selection=emptySet() }
            GlyphButton(Icons.AutoMirrored.Outlined.Forward,s("Forward","ارسال مجدد")) {
                vm.draft.value=chosen.joinToString("\n") { it.body }
                vm.destination.value=Destination("forward",folder=destination.folder)
                selection=emptySet()
            }
            GlyphButton(Icons.Outlined.Delete,s("Delete","حذف")) { delete=true }
        } else {
            TopAppBar(title={Row(Modifier.clickable { vm.details() },verticalAlignment=Alignment.CenterVertically) {
                Avatar(contact?.name ?: address,contact?.photo,spam=spam,size=38.dp)
                Spacer(Modifier.width(12.dp)); Text(contact?.name ?: address,fontSize=18.sp,maxLines=1,overflow=TextOverflow.Ellipsis,style=LocalTextStyle.current.copy(textDirection=TextDirection.ContentOrLtr))
            }},navigationIcon={GlyphButton(Icons.AutoMirrored.Outlined.ArrowBack,s("Back","بازگشت"),vm::back)},
                actions={
                    GlyphButton(Icons.Outlined.Call,s("Call","تماس")) { runCatching { context.startActivity(Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",address,null))) } }
                    Box {
                        GlyphButton(Icons.Outlined.MoreVert,s("More options","گزینه‌های بیشتر")) {menu=true}
                        DropdownMenu(menu,{menu=false}) {
                            DropdownMenuItem(text={Text(s("Details","جزئیات"))},onClick={menu=false;vm.details()})
                            DropdownMenuItem(text={Text(s("Select messages","انتخاب پیام‌ها"))},onClick={menu=false;selection=items.map { it.id }.toSet()})
                            DropdownMenuItem(text={Text(s("Archive","بایگانی"))},onClick={menu=false;vm.run { vm.repo.updateConversation(key){it.copy(archived=true)};vm.navigate("inbox") }})
                            DropdownMenuItem(text={Text(s("Block sender","مسدود کردن فرستنده"))},onClick={menu=false;block=true})
                        }
                    }
                },colors=TopAppBarDefaults.topAppBarColors(containerColor=colors.background),windowInsets=WindowInsets(0,0,0,0))
        }
        if(spam) Row(Modifier.fillMaxWidth().background(colors.surfaceContainerHigh).padding(horizontal=16.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
            Icon(Icons.Outlined.GppMaybe,null,tint=colors.error)
            Text(s("Spam conversation","گفتگوی هرزنامه"),Modifier.weight(1f).padding(horizontal=12.dp),fontSize=14.sp)
            TextButton(onClick={vm.run { vm.repo.restore(items,true); vm.openChat(address) }}) {Text(s("Not spam","هرزنامه نیست"))}
        }
        Box(Modifier.weight(1f).fillMaxWidth().background(colors.surface)) {
        LazyColumn(Modifier.fillMaxSize().alpha(if(boundaryCaptured || (items.isEmpty() && !loading)) 1f else 0f),state=list,reverseLayout=true,contentPadding=PaddingValues(horizontal=14.dp,vertical=20.dp),verticalArrangement=Arrangement.spacedBy(10.dp,Alignment.Bottom)) {
            itemsIndexed(reversedItems,key={_,m->m.id}) { index,m ->
                var showTimestamp by rememberSaveable(m.id) { mutableStateOf(true) }
                val date=SimpleDateFormat("EEE, MMM d",Locale.getDefault()).format(Date(m.date))
                val previous=reversedItems.getOrNull(index+1)?.let { SimpleDateFormat("EEE, MMM d",Locale.getDefault()).format(Date(it.date)) }
                Column {
                if(date!=previous) Text(date,Modifier.fillMaxWidth().padding(top=12.dp,bottom=20.dp),textAlign=TextAlign.Center,color=colors.onSurfaceVariant,fontSize=12.sp)
                if(m.id==firstUnreadId) NewMessagesDivider()
                Column(Modifier.fillMaxWidth(),horizontalAlignment=if(m.incoming) Alignment.Start else Alignment.End) {
                    Column(Modifier.widthIn(max=360.dp),horizontalAlignment=if(m.incoming) AbsoluteAlignment.Left else AbsoluteAlignment.Right) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        if(selection.isNotEmpty()) Checkbox(m.id in selection,{selection=if(m.id in selection) selection-m.id else selection+m.id})
                        Column(Modifier.widthIn(max=320.dp).clip(RoundedCornerShape(topStart=22.dp,topEnd=22.dp,bottomStart=if(m.incoming) 5.dp else 22.dp,bottomEnd=if(m.incoming) 22.dp else 5.dp))
                            .background(if(m.id in selection || m.id==destination.targetMessageId) colors.secondaryContainer else if(m.incoming) colors.surfaceContainerHigh else outgoing)
                            .combinedClickable(onClick={
                                if(selection.isNotEmpty()) selection=if(m.id in selection) selection-m.id else selection+m.id
                                else showTimestamp=!showTimestamp
                            },onLongClick={selection=selection+m.id})
                            .padding(horizontal=17.dp,vertical=12.dp)) {
                            val textColor=if(m.incoming) colors.onSurface else if(meta.theme==0) colors.onPrimaryContainer else Color(0xFFF5E7EF)
                            val messageText=remember(m.body,textColor,selection) {
                                buildAnnotatedString {
                                    append(m.body)
                                    val urlRanges=mutableListOf<IntRange>()
                                    val matcher=Patterns.WEB_URL.matcher(m.body)
                                    while(matcher.find()) {
                                        val start=matcher.start()
                                        var end=matcher.end()
                                        while(end>start && m.body[end-1] in ".,!?;:،؛؟)]}") end--
                                        if(end==start || (start>0 && m.body[start-1]=='@')) continue
                                        urlRanges.add(start until end)
                                        val link=m.body.substring(start,end)
                                        val url=if(link.startsWith("http://",true) || link.startsWith("https://",true)) link else "https://$link"
                                        addLink(LinkAnnotation.Clickable(
                                            tag=url,
                                            styles=TextLinkStyles(style=SpanStyle(color=textColor,textDecoration=TextDecoration.Underline)),
                                            linkInteractionListener={
                                                if(selection.isNotEmpty()) {
                                                    selection=if(m.id in selection) selection-m.id else selection+m.id
                                                } else {
                                                    try {
                                                        context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
                                                    } catch (_: android.content.ActivityNotFoundException) {
                                                        Toast.makeText(context,s("No app can open this link","برنامه‌ای برای باز کردن این پیوند یافت نشد"),Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            }),start,end)
                                    }
                                    findVerificationCodes(m.body).forEach { code ->
                                        if(urlRanges.none { it.first < code.last + 1 && code.first <= it.last }) {
                                            val value=m.body.substring(code.first,code.last+1)
                                            addLink(LinkAnnotation.Clickable(
                                                tag="copy-code:$value",
                                                styles=TextLinkStyles(style=SpanStyle(color=textColor,textDecoration=TextDecoration.Underline)),
                                                linkInteractionListener={
                                                    if(selection.isNotEmpty()) {
                                                        selection=if(m.id in selection) selection-m.id else selection+m.id
                                                    } else {
                                                        clipboard.setText(AnnotatedString(value))
                                                        Toast.makeText(context,s("Code copied","کد کپی شد"),Toast.LENGTH_SHORT).show()
                                                    }
                                                }),code.first,code.last+1)
                                        }
                                    }
                                }
                            }
                            Text(messageText,color=textColor,
                                style=MaterialTheme.typography.bodyLarge.copy(textDirection=TextDirection.ContentOrLtr))
                        }
                    }
                    Row(Modifier.padding(horizontal=7.dp,vertical=4.dp).clickable { showTimestamp=!showTimestamp },verticalAlignment=Alignment.CenterVertically) {
                        if(showTimestamp) Text(SimpleDateFormat("HH:mm",Locale.getDefault()).format(Date(m.date)),fontSize=11.sp,color=colors.onSurfaceVariant)
                        if(!m.incoming) {
                            Spacer(Modifier.width(5.dp))
                            Icon(when { m.type==5->Icons.Outlined.ErrorOutline; m.type==4->Icons.Outlined.Schedule; m.status==0->Icons.Outlined.DoneAll; else->Icons.Outlined.Check },null,Modifier.size(14.dp),tint=if(m.type==5) colors.error else colors.onSurfaceVariant)
                            Text(when {m.type==5->s("Not sent","ارسال نشد");m.type==4->s("Sending","در حال ارسال");m.status==0->s("Delivered","تحویل شد");m.status>=64->s("Delivery failed","تحویل نشد");else->s("Sent","ارسال شد")},fontSize=11.sp,color=colors.onSurfaceVariant,modifier=Modifier.padding(start=4.dp))
                        }
                    }
                    if(m.type==5) TextButton(onClick={vm.run {vm.repo.retry(m)}}) {Text(s("Retry","تلاش دوباره"))}
                    }
                }
                }
            }
        }
        if(!boundaryCaptured && (items.isNotEmpty() || loading)) CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp),strokeWidth=3.dp)
        }
        if(!spam) {
            Row(Modifier.fillMaxWidth().padding(start=12.dp,end=12.dp,bottom=10.dp,top=8.dp),verticalAlignment=Alignment.Bottom) {
                TextField(draft,{vm.draft.value=it},Modifier.weight(1f),placeholder={Text(s("Text message","پیام متنی"))},maxLines=6,
                    trailingIcon=if(sims.size>1) { { ComposerSimPicker(sims,sim) { selected ->
                        sim=selected
                        vm.run {vm.repo.updateConversation(key){it.copy(sim=selected)}}
                    } } } else null,
                    shape=RoundedCornerShape(28.dp),textStyle=LocalTextStyle.current.copy(textDirection=TextDirection.ContentOrLtr),
                    colors=TextFieldDefaults.colors(focusedContainerColor=colors.surfaceContainerHigh,unfocusedContainerColor=colors.surfaceContainerHigh,
                        focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent))
                Spacer(Modifier.width(8.dp))
                FilledIconButton(onClick={vm.send(address,sim)},enabled=draft.isNotBlank() && !busy,modifier=Modifier.size(54.dp)) {
                    if(busy) CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp) else Icon(Icons.AutoMirrored.Outlined.Send,s("Send SMS","ارسال پیامک"))
                }
            }
        }
    }
}

@Composable fun NewMessagesDivider() {
    val s=LocalWords.current
    val colors=MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical=14.dp),verticalAlignment=Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f),color=colors.primary.copy(alpha=.45f))
        Text(s("New messages","پیام‌های جدید"),Modifier.padding(horizontal=12.dp),color=colors.primary,fontSize=12.sp)
        HorizontalDivider(Modifier.weight(1f),color=colors.primary.copy(alpha=.45f))
    }
}

@Composable fun ComposerSimPicker(sims: List<Sim>, selectedId: Int, onSelect: (Int)->Unit) {
    val s=LocalWords.current
    var expanded by remember { mutableStateOf(false) }
    val selected=sims.firstOrNull { it.id==selectedId }
    val slot=selected?.slot?.takeIf { it>0 } ?: selected?.let { sims.indexOf(it)+1 }
    Box {
        IconButton(onClick={expanded=true},modifier=Modifier.size(44.dp)) {
            Box(Modifier.size(26.dp)) {
                Icon(Icons.Outlined.SimCard,s("Choose SIM","انتخاب سیم‌کارت"),Modifier.size(22.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
                if(slot!=null) Text(slot.toString(),Modifier.align(Alignment.BottomEnd).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal=2.dp),
                    color=MaterialTheme.colorScheme.onSurface,fontSize=10.sp,lineHeight=11.sp)
            }
        }
        DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}) {
            sims.forEach { item ->
                DropdownMenuItem(text={Text(item.label)},
                    trailingIcon={if(item.id==selectedId) Icon(Icons.Outlined.Check,null)},
                    onClick={expanded=false;onSelect(item.id)})
            }
        }
    }
}

@Composable fun ForwardScreen(vm: NavaViewModel) {
    val s=LocalWords.current; var to by rememberSaveable { mutableStateOf("") }
    val text by vm.draft.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        PageBar(s("Forward message","ارسال مجدد پیام"),vm::back)
        OutlinedTextField(to,{to=it},Modifier.fillMaxWidth().padding(20.dp),label={Text(s("Phone number","شماره تلفن"))},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Phone),singleLine=true)
        Text(text,Modifier.padding(20.dp),maxLines=8,overflow=TextOverflow.Ellipsis)
        Button(onClick={vm.openChat(to,initialDraft=text)},enabled=SenderNormalizer.canSend(to),modifier=Modifier.align(Alignment.End).padding(20.dp)) {Text(s("Continue","ادامه"))}
    }
}
