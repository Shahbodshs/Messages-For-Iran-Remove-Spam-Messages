package app.nava.sms.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nava.sms.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable fun NavaRoot(vm: NavaViewModel, requestRole: ()->Unit, requestPermissions: ()->Unit, keyboardInsets: WindowInsets = WindowInsets.ime) {
    val prefs by vm.preferences.collectAsStateWithLifecycle()
    val destination by vm.destination.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val repoError by vm.repo.error.collectAsStateWithLifecycle()
    val snack=remember { SnackbarHostState() }
    val pageStates = rememberSaveableStateHolder()
    LaunchedEffect(error,repoError) { (error ?: repoError)?.let { snack.showSnackbar(it); vm.error.value=null; vm.repo.error.value=null } }
    BackHandler(destination.screen!="inbox") { vm.back() }
    NavaTheme(prefs) {
        val s=LocalWords.current
        CompositionLocalProvider(LocalLayoutDirection provides if(s.fa) LayoutDirection.Rtl else LayoutDirection.Ltr) {
            Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
                val design=LocalDesignTheme.current
                Box(Modifier.fillMaxSize().then(if(destination.screen=="inbox") Modifier.inboxArtwork(design) else Modifier).statusBarsPadding().windowInsetsPadding(keyboardInsets).navigationBarsPadding(),contentAlignment=Alignment.TopCenter) {
                    Column(Modifier.fillMaxSize().widthIn(max=840.dp)) {
                        Crossfade(destination.screen,label="page") { screen ->
                            pageStates.SaveableStateProvider(screen) {
                            when(screen) {
                                "inbox","spam","archive" -> Inbox(vm,screen,requestRole,requestPermissions)
                                "chat" -> key(destination.address,destination.folder,destination.targetMessageId) { ChatScreen(vm,destination) }
                                "compose" -> ComposeScreen(vm)
                                "forward" -> ForwardScreen(vm)
                                "details","links","theme" -> DetailsScreen(vm,destination)
                                else -> SettingsScreen(vm,screen,requestRole,requestPermissions)
                            }
                            }
                        }
                    }
                    SnackbarHost(snack,Modifier.align(Alignment.BottomCenter).padding(16.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Inbox(vm: NavaViewModel,folder: String,requestRole: ()->Unit,requestPermissions: ()->Unit) {
    val s=LocalWords.current; val colors=MaterialTheme.colorScheme
    val design=LocalDesignTheme.current
    val styled=folder=="inbox" && design in listOf("modern","gradient","light")
    val all by vm.conversations.collectAsStateWithLifecycle()
    val senders by vm.senders.collectAsStateWithLifecycle()
    val isDefault by vm.defaultRole.collectAsStateWithLifecycle()
    val permission by vm.smsPermission.collectAsStateWithLifecycle()
    val mms by vm.mmsCount.collectAsStateWithLifecycle()
    val historyScan by vm.repo.historyScan.collectAsStateWithLifecycle()
    val loading by vm.repo.loading.collectAsStateWithLifecycle()
    var search by rememberSaveable(folder) { mutableStateOf("") }
    var searchOpen by rememberSaveable(folder) { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(searchOpen) { if(searchOpen) searchFocus.requestFocus() }
    BackHandler(enabled=folder=="inbox" && (searchOpen || search.isNotEmpty() || searchFocused)) {
        search=""
        searchOpen=false
        focusManager.clearFocus()
    }
    var menu by remember { mutableStateOf(false) }
    var selection by remember(folder) { mutableStateOf(setOf<String>()) }
    var delete by remember { mutableStateOf(false) }
    val spam=folder=="spam"
    var conversations by remember(folder) { mutableStateOf<List<Conversation>>(emptyList()) }
    var results by remember(folder) { mutableStateOf(SearchResults(emptyList(),emptyList())) }
    var appliedQuery by remember(folder) { mutableStateOf("") }
    var searching by remember(folder) { mutableStateOf(true) }
    LaunchedEffect(all,folder,search) {
        val source = all
        val query = search
        searching=true
        if(query.isNotBlank()) {
            delay(500)
            results=withContext(Dispatchers.Default) { findSearchResults(source,query) }
            appliedQuery=query
        } else {
            conversations=withContext(Dispatchers.Default) { filterConversations(source,folder,"") }
            appliedQuery=""
        }
        searching=false
    }
    val selected=remember(conversations,selection) { conversations.filter { it.key in selection } }
    val selectedMessages=remember(selected) { selected.flatMap { it.messages } }
    val inboxList=rememberLazyListState()
    val searchList=rememberLazyListState()
    var lastSearch by rememberSaveable(folder) { mutableStateOf("") }
    LaunchedEffect(search) {
        if(search!=lastSearch) {
            searchList.scrollToItem(0)
            lastSearch=search
        }
    }
    val isSearch=folder=="inbox" && search.isNotBlank()
    val list=if(isSearch) searchList else inboxList
    val visibleResults=if(appliedQuery==search) results else SearchResults(emptyList(),emptyList())
    val scope=rememberCoroutineScope()
    val showScrollToTop by remember(list) { derivedStateOf {list.firstVisibleItemIndex>4} }
    if(delete) ConfirmDelete(selectedMessages.size,{delete=false}) { vm.run { vm.repo.delete(selectedMessages) }; selection=emptySet(); delete=false }
    Column(Modifier.fillMaxSize()) {
        if(selection.isNotEmpty()) {
            PageBar(selection.size.toString(),{selection=emptySet()}) {
                GlyphButton(Icons.Outlined.DoneAll,s("Mark as read","علامت‌گذاری به‌عنوان خوانده‌شده")) { vm.run { vm.repo.markRead(selectedMessages) }; selection=emptySet() }
                if(spam) GlyphButton(Icons.Outlined.MoveToInbox,s("Restore","بازیابی")) { vm.run { vm.repo.restore(selectedMessages,false) }; selection=emptySet() }
                else {
                    GlyphButton(Icons.Outlined.PushPin,s("Pin","سنجاق")) { vm.run { selected.forEach { c -> vm.repo.updateConversation(c.key) { it.copy(pinned=!c.meta.pinned) } } }; selection=emptySet() }
                    GlyphButton(if(folder=="archive") Icons.Outlined.Unarchive else Icons.Outlined.Archive,s("Archive or restore","بایگانی یا بازیابی")) {
                        vm.run { selected.forEach { c -> vm.repo.updateConversation(c.key) { it.copy(archived=folder!="archive") } } }; selection=emptySet()
                    }
                }
                GlyphButton(Icons.Outlined.Delete,s("Delete","حذف")) { delete=true }
            }
        } else if(folder=="inbox") {
            if(styled && !searchOpen) Spacer(Modifier.height(38.dp))
            Row(Modifier.fillMaxWidth().height(if(styled && !searchOpen) 74.dp else 64.dp).padding(start=if(styled) 24.dp else 16.dp,end=12.dp),verticalAlignment=Alignment.CenterVertically) {
                if(searchOpen) {
                    GlyphButton(Icons.AutoMirrored.Outlined.ArrowBack,s("Close search","بستن جستجو")) {
                        search="";searchOpen=false;focusManager.clearFocus()
                    }
                    TextField(search,{search=it},Modifier.weight(1f).focusRequester(searchFocus).onFocusChanged { searchFocused=it.isFocused },placeholder={Text(s("Search messages","جستجوی پیام‌ها"))},singleLine=true,
                        colors=TextFieldDefaults.colors(focusedContainerColor=Color.Transparent,unfocusedContainerColor=Color.Transparent,
                            focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent))
                    if(search.isNotEmpty()) GlyphButton(Icons.Outlined.Close,s("Clear search","پاک کردن جستجو")) { search="" }
                } else {
                    Text(s("Messages","پیام‌ها"),Modifier.weight(1f).fillMaxHeight().clickable { scope.launch { inboxList.animateScrollToItem(0) } }
                        .wrapContentHeight(Alignment.CenterVertically).padding(start=4.dp),fontSize=if(styled) 30.sp else 23.sp,letterSpacing=if(styled) (-1).sp else 0.sp,fontWeight=FontWeight.Bold,color=colors.onBackground,maxLines=1)
                    GlyphButton(Icons.Outlined.Search,s("Search","جستجو")) { searchOpen=true }
                }
                if(!searchOpen) {
                Box {
                    IconButton(onClick={menu=true}) { Icon(Icons.Outlined.MoreVert,s("Messages menu","فهرست پیام‌ها")) }
                    DropdownMenu(menu,{menu=false}) {
                        DropdownMenuItem(text={Text(s("Messages","پیام‌ها"))},onClick={},enabled=false)
                        HorizontalDivider()
                        DropdownMenuItem(text={Text(s("Spam & blocked","هرزنامه و مسدودشده‌ها"))},leadingIcon={Icon(Icons.Outlined.Report,null)},onClick={menu=false;vm.navigate("spam")})
                        DropdownMenuItem(text={Text(s("Archived","بایگانی‌شده"))},leadingIcon={Icon(Icons.Outlined.Archive,null)},onClick={menu=false;vm.navigate("archive")})
                        DropdownMenuItem(text={Text(s("Mark all as read","خواندن همه پیام‌ها"))},leadingIcon={Icon(Icons.Outlined.DoneAll,null)},enabled=!loading && !searching && !isSearch,onClick={menu=false;vm.run { vm.repo.markRead(conversations.flatMap { it.messages }) }})
                        DropdownMenuItem(text={Text(s("Settings","تنظیمات"))},leadingIcon={Icon(Icons.Outlined.Settings,null)},onClick={menu=false;vm.navigate("settings")})
                    }
                }
                }
            }
        } else {
            PageBar(if(spam) s("Spam and blocked","هرزنامه و مسدودشده‌ها") else s("Archived","بایگانی‌شده"),vm::back) {
                Box {
                    GlyphButton(Icons.Outlined.MoreVert,s("More options","گزینه‌های بیشتر")) { menu=true }
                    DropdownMenu(menu,{menu=false}) {
                        DropdownMenuItem(text={Text(s("Select all","انتخاب همه"))},onClick={menu=false; selection=conversations.map { it.key }.toSet()})
                        if(spam) DropdownMenuItem(text={Text(s("Spam protection","محافظت از هرزنامه"))},onClick={menu=false;vm.navigate("protection")})
                    }
                }
            }
        }
        if(!isDefault || !permission) {
            Row(Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(24.dp)).background(colors.primaryContainer).padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
                Icon(Icons.Outlined.Sms,null,tint=colors.onPrimaryContainer)
                Text(if(!isDefault) s("Make Messages your SMS app","پیام‌ها را برنامه پیامک پیش‌فرض کنید") else s("Allow SMS access","دسترسی پیامک را فعال کنید"),Modifier.weight(1f).padding(horizontal=12.dp),color=colors.onPrimaryContainer)
                TextButton(onClick=if(!isDefault) requestRole else requestPermissions) { Text(s("Set up","راه‌اندازی"),color=colors.onPrimaryContainer) }
            }
            if(folder=="inbox" && !permission) Text(s("Existing messages will be checked for spam once setup is complete.","پس از راه‌اندازی، پیام‌های قبلی برای شناسایی هرزنامه بررسی می‌شوند."),
                Modifier.padding(start=24.dp,end=24.dp,bottom=16.dp),fontSize=13.sp,color=colors.onSurfaceVariant)
        }
        if(folder=="inbox" && historyScan.phase != HistoryScanPhase.IDLE &&
            (historyScan.phase != HistoryScanPhase.COMPLETE || historyScan.total>0)) {
            HistoryScanBanner(historyScan,{vm.navigate("spam")},vm.repo::startInitialHistoryScan,vm.repo::dismissHistoryScan)
        }
        if(loading || searching) LinearProgressIndicator(Modifier.fillMaxWidth())
        if(mms>0 && folder=="inbox") TextButton(onClick={vm.navigate("privacy")},modifier=Modifier.padding(horizontal=16.dp)) { Text(s("MMS received · SMS only in this version","MMS دریافت شد · این نسخه فقط پیامک را پشتیبانی می‌کند")) }
        Box(Modifier.weight(1f).fillMaxWidth().then(if(styled) Modifier else Modifier.clip(RoundedCornerShape(topStart=30.dp,topEnd=30.dp)).background(colors.surface))) {
            if((if(isSearch) visibleResults.contacts.isEmpty() && visibleResults.messages.isEmpty() else conversations.isEmpty()) && !loading && !searching) EmptyState(if(spam) Icons.Outlined.GppGood else Icons.AutoMirrored.Outlined.Chat,
                if(search.isNotBlank()) s("No results","نتیجه‌ای یافت نشد") else if(spam) s("No spam here","هرزنامه‌ای وجود ندارد") else if(folder=="archive") s("Nothing archived","بایگانی خالی است") else s("Your conversations live here","گفتگوهای شما اینجا هستند"),
                if(spam) s("Filtered messages stay here, quietly.","پیام‌های فیلترشده بی‌صدا اینجا نگهداری می‌شوند.") else s("Start a chat, or make Messages your default SMS app to see your messages.","گفتگو را شروع کنید یا پیام‌ها را برنامه پیامک پیش‌فرض قرار دهید."))
            if(!searching || (if(isSearch) visibleResults.messages.isNotEmpty() || visibleResults.contacts.isNotEmpty() else conversations.isNotEmpty())) LazyColumn(state=list,contentPadding=PaddingValues(top=8.dp,bottom=100.dp)) {
                if(isSearch) {
                    if(visibleResults.contacts.isNotEmpty()) {
                        item(key="contacts_header") { Text(s("People","افراد"),Modifier.padding(start=24.dp,top=16.dp,bottom=4.dp),color=colors.primary,fontSize=14.sp) }
                        items(visibleResults.contacts,key={"contact:"+it.key}) { c ->
                            ConversationRow(c,false,false,false,onClick={focusManager.clearFocus();vm.openChat(c.address,if(c.meta.archived) "archive" else "inbox",returnScreen="inbox")},onLongClick={},compact=true)
                        }
                    }
                    if(visibleResults.messages.isNotEmpty()) {
                        item(key="messages_header") { Text(s("Messages","پیام‌ها"),Modifier.padding(start=24.dp,top=16.dp,bottom=4.dp),color=colors.primary,fontSize=14.sp) }
                        items(visibleResults.messages,key={"message:"+it.message.id}) { hit ->
                            ConversationRow(hit.conversation.copy(messages=listOf(hit.message)),false,false,false,
                                onClick={focusManager.clearFocus();vm.openChat(hit.message.address,hit.folder,targetMessageId=hit.message.id,returnScreen="inbox")},onLongClick={},compact=true)
                        }
                    }
                } else {
                    items(conversations,key={it.key}) { c ->
                        ConversationRow(c,spam,senders.any { it.key==c.key && it.policy=="BLOCKED" },c.key in selection,
                            onClick={if(selection.isEmpty()) vm.openChat(c.address,folder) else selection=if(c.key in selection) selection-c.key else selection+c.key},
                            onLongClick={selection=selection+c.key},compact=!spam,featured=styled && c.key==conversations.firstOrNull()?.key)
                    }
                }
            }
            if(folder=="inbox" && !searchOpen && selection.isEmpty()) {
                if(styled) FloatingActionButton(onClick={vm.navigate("compose")},
                    containerColor=if(design=="gradient") Color(0xFF9364EA) else Color(0xFF4C65EF),contentColor=Color.White,
                    modifier=Modifier.align(Alignment.BottomEnd).padding(20.dp).size(64.dp),shape=RoundedCornerShape(22.dp)) {
                    Icon(Icons.Outlined.Edit,s("Start chat","شروع گفتگو"))
                } else ExtendedFloatingActionButton(onClick={vm.navigate("compose")},
                    icon={Icon(Icons.Outlined.Edit,null)},text={Text(s("Start chat","شروع گفتگو"))},
                    containerColor=colors.primaryContainer,contentColor=colors.onPrimaryContainer,
                    modifier=Modifier.align(Alignment.BottomEnd).padding(20.dp),shape=RoundedCornerShape(20.dp))
            }
            if(showScrollToTop && folder!="inbox") SmallFloatingActionButton(onClick={scope.launch { list.animateScrollToItem(0) }},
                modifier=Modifier.align(Alignment.BottomCenter).padding(bottom=24.dp),containerColor=colors.surfaceContainerHighest,shape=CircleShape) { Icon(Icons.Outlined.ArrowUpward,s("Back to top","بازگشت به بالا")) }
        }
    }
}

@Composable fun HistoryScanBanner(progress: HistoryScanProgress,onReview: ()->Unit,onRetry: ()->Unit,onDismiss: ()->Unit) {
    val s=LocalWords.current; val colors=MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=8.dp),shape=RoundedCornerShape(24.dp),color=colors.surfaceContainerHigh) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Icon(Icons.Outlined.GppGood,null,tint=colors.primary)
                Text(when(progress.phase) {
                    HistoryScanPhase.SCANNING -> s("Checking existing messages…","در حال بررسی پیام‌های قبلی…")
                    HistoryScanPhase.FAILED -> s("Message scan paused","بررسی پیام‌ها متوقف شد")
                    else -> s("Message scan complete","بررسی پیام‌ها کامل شد")
                },Modifier.weight(1f).padding(start=12.dp),fontWeight=FontWeight.Medium)
                if(progress.phase==HistoryScanPhase.COMPLETE) GlyphButton(Icons.Outlined.Close,s("Dismiss","بستن"),onDismiss)
            }
            Spacer(Modifier.height(8.dp))
            Text(when(progress.phase) {
                HistoryScanPhase.SCANNING -> s("${progress.checked} of ${progress.total} messages checked","${progress.checked} از ${progress.total} پیام بررسی شد")
                HistoryScanPhase.FAILED -> s("Completed checks are saved. Restore SMS access and retry.","بررسی‌های انجام‌شده ذخیره شده‌اند. دسترسی پیامک را فعال و دوباره تلاش کنید.")
                else -> s("${progress.total} messages checked · ${progress.spam} in spam","${progress.total} پیام بررسی شد · ${progress.spam} هرزنامه")
            },fontSize=14.sp,color=colors.onSurfaceVariant)
            if(progress.phase==HistoryScanPhase.SCANNING) {
                Spacer(Modifier.height(12.dp))
                if(progress.total==0) LinearProgressIndicator(Modifier.fillMaxWidth())
                else LinearProgressIndicator(progress={progress.checked.toFloat()/progress.total},modifier=Modifier.fillMaxWidth())
            } else if(progress.phase==HistoryScanPhase.COMPLETE) {
                TextButton(onClick=onReview) { Text(s("Review spam","بررسی هرزنامه")) }
            } else if(progress.phase==HistoryScanPhase.FAILED) {
                TextButton(onClick=onRetry) { Text(s("Retry scan","تلاش دوباره")) }
            }
        }
    }
}
