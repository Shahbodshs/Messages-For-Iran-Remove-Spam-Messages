package app.nava.sms

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import app.nava.sms.data.*
import app.nava.sms.ui.*
import app.nava.core.SenderNormalizer
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File

/** Actual Compose screens rendered with deterministic fixture data; no user/provider SMS is seeded. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35], qualifiers="w393dp-h851dp-440dpi", application=NavaApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class UiRenderTest {
    @get:Rule val ui=createAndroidComposeRule<ComponentActivity>()
    private fun model(): NavaViewModel {
        val app=ApplicationProvider.getApplicationContext<NavaApp>()
        val vm=NavaViewModel(app)
        vm.defaultRole.value=true;vm.smsPermission.value=true
        val samples=listOf(
            "0999 862 2513" to "لوکس‌ترین اتاق شهر برای توست 🤍",
            "+98500031638" to "محصولات لاغری معتبر، تا 25% تخفیف فقط در تپسی‌دکتر 🧡",
            "+985000350003500035" to "تمدید کنسرت ناصر زینلی",
            "050 0030 0805" to "تو دو دقیقه اعتبار ترب‌پی بگیر و ببین کدوم فروشگاه‌ها تخفیف ۸ میلیونی گذاشت",
            "0999 862 5765" to "نگران نباشید ساعت 14، بار جدید ماهی‌ها و لوازم شارژ میشن",
            "Balrancell" to "هدیه شما آماده استفاده است!",
            "90009284" to "هر خریدت از شهردیجیتال جایزه داره 🟢",
            "021 7876 1000" to "تیر آخر بلک‌فرایدی پت‌آباد! 🎯")
        vm.repo.messages.value=samples.mapIndexed {i,(address,body)->Sms(i.toLong()+1,address,body+"…",System.currentTimeMillis()-i*60000L,0,1,true,-1,1,i.toLong()+1,true,"PROMOTIONAL_CONTENT","تخفیف",i%3!=0)}
        runBlocking {listOf(0,2,6).forEach {i->val address=samples[i].first;vm.repo.dao.saveSender(SenderEntry(SenderNormalizer.key(address),address,"BLOCKED"))}}
        return vm
    }
    @Test fun spamScreenRendersActualRows() {
        val vm=model()
        ui.setContent {NavaTheme(Preferences(appearance="dark",language="en")) { Surface(color=MaterialTheme.colorScheme.background) {Inbox(vm,"spam",{}, {})} }}
        ui.waitUntil(15000) {vm.conversations.value.isNotEmpty()}
        ui.onNodeWithText("Spam and blocked").assertExists()
        ui.waitUntil(15000) {ui.onAllNodesWithText("+98500031638").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("+98500031638").assertExists()
        capture("spam-dark.png")
    }
    @Test fun settingsCanNavigateToAppearance() {
        val vm=model()
        ui.setContent {NavaTheme(Preferences(appearance="light",language="en")) {Surface(color=MaterialTheme.colorScheme.background) {SettingsScreen(vm,"settings",{}, {})}}}
        ui.onNodeWithText("Appearance").performClick()
        org.junit.Assert.assertEquals("appearance",vm.destination.value.screen)
        capture("settings-light.png")
    }
    @Test fun persianSettingsRender() {
        val vm=model()
        ui.setContent {NavaTheme(Preferences(appearance="dark",language="fa")) {CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {Surface(color=MaterialTheme.colorScheme.background) {SettingsScreen(vm,"protection",{}, {})}}}}
        ui.onAllNodesWithText("محافظت از هرزنامه").onFirst().assertExists()
        capture("protection-persian.png")
    }
    @Test fun conversationAndComposerRenderWithoutClipping() {
        val vm=model()
        val address="09121234567" // Synthetic test number from the supplied specification.
        vm.repo.messages.value=listOf(
            Sms(101,address,"سلام، ساعت پنج می‌بینمت.",System.currentTimeMillis()-120000,0,1,true,-1,1,99),
            Sms(102,address,"عالیه، می‌بینمت!",System.currentTimeMillis()-60000,0,2,true,0,1,99))
        vm.draft.value=""
        ui.setContent {NavaTheme(Preferences(appearance="dark",language="en")) {Surface(color=MaterialTheme.colorScheme.background) {ChatScreen(vm,Destination("chat",address))}}}
        ui.onNodeWithText("Text message").assertExists()
        ui.onNodeWithText("Delivered").assertExists()
        ui.onNodeWithContentDescription("Send SMS").assertIsNotEnabled()
        ui.onNodeWithText("Text message").performTextInput("Hello")
        ui.onNodeWithContentDescription("Send SMS").assertIsEnabled()
        capture("conversation-dark.png")
    }
    @Test fun inboxStartChatNavigationWorks() {
        val vm=model()
        vm.repo.messages.value=vm.repo.messages.value.map {it.copy(spam=false)}
        ui.setContent {NavaTheme(Preferences(appearance="dark",language="en")) {Surface(color=MaterialTheme.colorScheme.background) {Inbox(vm,"inbox",{}, {})}}}
        ui.onNodeWithText("Messages").assertExists()
        ui.onNodeWithContentDescription("Search").assertExists()
        capture("inbox-dark.png")
        ui.onNodeWithText("Start chat", useUnmergedTree=true).performClick()
        org.junit.Assert.assertEquals("compose",vm.destination.value.screen)
    }
    @Test fun firstScanProgressAndReviewActionAreVisible() {
        val vm=model()
        vm.repo.historyScan.value=HistoryScanProgress(HistoryScanPhase.SCANNING,50,125,20)
        ui.setContent {NavaTheme(Preferences(appearance="dark",language="en")) {Surface(color=MaterialTheme.colorScheme.background) {Inbox(vm,"inbox",{}, {})}}}
        ui.onNodeWithText("Checking existing messages…").assertExists()
        ui.onNodeWithText("50 of 125 messages checked").assertExists()
        capture("first-scan-dark.png")
        ui.runOnIdle {vm.repo.historyScan.value=HistoryScanProgress(HistoryScanPhase.COMPLETE,125,125,45)}
        ui.onNodeWithText("125 messages checked · 45 in spam").assertExists()
        ui.onNodeWithText("Review spam").performClick()
        org.junit.Assert.assertEquals("spam",vm.destination.value.screen)
    }
    @Test fun scrollingPositionSurvivesLeavingAndReturningToInbox() {
        val vm=model()
        vm.repo.messages.value=(0 until 40).map { i ->
            val address="0912" + i.toString().padStart(7, '0')
            Sms(1000L+i,address,"Message $i",System.currentTimeMillis()-i*60000L,0,1,true,-1,1,1000L+i)
        }
        ui.setContent { NavaRoot(vm,{}, {}) }
        ui.waitUntil(15000) { vm.conversations.value.size == 40 }
        ui.waitUntil(15000) {ui.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()}
        ui.onNode(hasScrollAction()).performScrollToIndex(20)
        ui.onNodeWithText("Message 20").assertIsDisplayed()
        ui.runOnIdle { vm.navigate("settings") }
        ui.onNodeWithText("Appearance").assertExists()
        ui.runOnIdle { vm.back() }
        ui.onNodeWithText("Message 20").assertIsDisplayed()
    }
    @Test fun searchMatchesPersianAndClearsAfterTyping() {
        val vm=model()
        vm.repo.messages.value=listOf(
            Sms(201,"09121234567","پیام بانک ملّت",2000,0,1,true,-1,1,201),
            Sms(202,"09121234568","Hello from Mellat",1000,0,1,true,-1,1,202))
        ui.setContent {NavaTheme(Preferences(appearance="dark",language="en")) {Surface {Inbox(vm,"inbox",{}, {})}}}
        ui.waitUntil(15000) { ui.onAllNodesWithText("Hello from Mellat").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Search").performClick()
        val field=ui.onNodeWithText("Search messages")
        field.performTextInput("mellat")
        ui.waitUntil(15000) { ui.onAllNodesWithText("پیام بانک ملّت").fetchSemanticsNodes().isEmpty() && ui.onAllNodesWithText("Hello from Mellat").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Hello from Mellat").assertExists()
        ui.onNodeWithText("mellat").performTextClearance()
        ui.waitUntil(15000) { ui.onAllNodesWithText("پیام بانک ملّت").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Hello from Mellat").assertExists()
    }
    @Test fun backClearsSearchInsteadOfLeavingInbox() {
        val vm=model()
        vm.repo.messages.value=listOf(Sms(301,"09121234567","Mellat message",1000,0,1,true,-1,1,301))
        ui.setContent {NavaRoot(vm,{}, {})}
        ui.waitUntil(15000) { ui.onAllNodesWithText("Mellat message").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Search").performClick()
        ui.onNodeWithText("Search messages").performTextInput("mellat")
        ui.onNodeWithText("mellat").assertExists()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithText("Messages").assertExists()
        ui.onNodeWithContentDescription("Search").assertExists()
        ui.onNodeWithText("mellat").assertDoesNotExist()
        org.junit.Assert.assertEquals("inbox",vm.destination.value.screen)
        ui.waitUntil(15000) { ui.onAllNodesWithText("Mellat message").fetchSemanticsNodes().isNotEmpty() }
    }
    @Test fun backClosesEmptySearchAndRestoresTitle() {
        val vm=model()
        ui.setContent { NavaRoot(vm,{}, {}) }
        ui.onNodeWithContentDescription("Search").performClick()
        ui.onNodeWithText("Search messages").assertExists()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithText("Messages").assertExists()
        ui.onNodeWithContentDescription("Search").assertExists()
        org.junit.Assert.assertEquals("inbox",vm.destination.value.screen)
    }
    @Test fun selectingSearchResultOpensTheExactMessage() {
        val vm=model()
        val address="09121234567"
        vm.repo.messages.value=listOf(
            Sms(601,address,"Match old",1000,0,1,true,-1,1,99),
            Sms(602,address,"ordinary message",2000,0,1,true,-1,1,99),
            Sms(603,address,"Match new",3000,0,1,true,-1,1,99))
        ui.setContent {NavaTheme(Preferences(appearance="dark",language="en")) {Surface {Inbox(vm,"inbox",{}, {})}}}
        ui.onNodeWithContentDescription("Search").performClick()
        ui.onNodeWithText("Search messages").performTextInput("Match")
        ui.waitUntil(15000) {ui.onAllNodesWithText("Match old").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("Match new").assertExists()
        ui.onNodeWithText("Match old").performClick()
        org.junit.Assert.assertEquals("chat",vm.destination.value.screen)
        org.junit.Assert.assertEquals(601L,vm.destination.value.targetMessageId)
        org.junit.Assert.assertEquals(address,vm.destination.value.address)
    }
    @Test fun chatOpensAtLatestOrRequestedMessageWithoutAnimatedScroll() {
        val vm=model()
        val address="09121234567"
        vm.repo.messages.value=(0 until 100).map { i -> Sms(700L+i,address,"Marker $i",i*60000L,0,1,true,-1,1,99) }
        ui.setContent {NavaTheme(Preferences(appearance="dark",language="en")) {Surface {ChatScreen(vm,Destination("chat",address,targetMessageId=720L))}}}
        ui.onNodeWithText("Marker 20").assertIsDisplayed()
        ui.onNodeWithText("Marker 99").assertDoesNotExist()
    }
    @Test fun chatNormallyStartsAtLatestMessage() {
        val vm=model()
        val address="09121234567"
        vm.repo.messages.value=(0 until 100).map { i -> Sms(900L+i,address,"Item $i",i*60000L,0,1,true,-1,1,99) }
        ui.setContent {NavaTheme(Preferences(appearance="dark",language="en")) {Surface {ChatScreen(vm,Destination("chat",address))}}}
        ui.onNodeWithText("Item 99").assertIsDisplayed()
        ui.onNodeWithText("Item 0").assertDoesNotExist()
    }
    @Test fun searchResultNavigatesToOlderMessageInTheActualChat() {
        val vm=model()
        val address="09121234567"
        vm.repo.messages.value=(0 until 100).map { i ->
            Sms(1100L+i,address,if(i==20) "Unique target word" else "Other $i",i*60000L,0,1,true,-1,1,99)
        }
        ui.setContent { NavaRoot(vm,{}, {}) }
        ui.onNodeWithContentDescription("Search").performClick()
        ui.onNodeWithText("Search messages").performTextInput("Unique target")
        ui.waitUntil(15000) { ui.onAllNodesWithText("Unique target word").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Unique target word").performClick()
        ui.waitUntil(15000) {vm.destination.value.screen=="chat"}
        ui.onNodeWithText("Text message").assertExists()
        ui.onNodeWithText("Unique target word").assertIsDisplayed()
        ui.onNodeWithText("Other 99").assertDoesNotExist()
        org.junit.Assert.assertEquals(1120L,vm.destination.value.targetMessageId)
        ui.runOnIdle { vm.back() }
        ui.waitUntil(15000) { vm.destination.value.screen=="inbox" }
        ui.onNodeWithText("Unique target").assertExists()
        ui.waitUntil(15000) { ui.onAllNodesWithText("Unique target word").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Close search").performClick()
        ui.onNodeWithText("Messages").assertExists()
    }
    @Test fun reopeningAChatStartsAtLatestInsteadOfRestoringOldScroll() {
        val vm=model()
        val address="09121234567"
        vm.repo.messages.value=(0 until 100).map { i -> Sms(1300L+i,address,"Thread item $i",i*60000L,0,1,true,-1,1,99) }
        ui.setContent { NavaRoot(vm,{}, {}) }
        ui.waitUntil(15000) { ui.onAllNodesWithText("Thread item 99").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Thread item 99").performClick()
        ui.waitUntil(15000) { vm.destination.value.screen=="chat" }
        ui.onNodeWithText("Text message").assertExists()
        ui.onNode(hasScrollAction()).performScrollToIndex(20)
        ui.onNodeWithText("Thread item 79").assertIsDisplayed()
        ui.runOnIdle { vm.back() }
        ui.waitUntil(15000) { vm.destination.value.screen=="inbox" }
        ui.waitUntil(15000) { ui.onAllNodesWithText("Thread item 99").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Thread item 99").performClick()
        ui.waitUntil(15000) { vm.destination.value.screen=="chat" }
        ui.onNodeWithText("Text message").assertExists()
        ui.onNodeWithText("Thread item 99").assertIsDisplayed()
    }
    @Test fun keyboardInsetsLiftComposerAndKeepLatestMessageVisible() {
        val vm=model()
        val address="09121234567"
        vm.repo.messages.value=(0 until 40).map { i -> Sms(1500L+i,address,"Keyboard item $i",i*60000L,0,1,true,-1,1,99) }
        vm.destination.value=Destination("chat",address)
        var keyboardVisible by mutableStateOf(false)
        ui.setContent { NavaRoot(vm,{}, {},keyboardInsets=WindowInsets(bottom=if(keyboardVisible) 300.dp else 0.dp)) }
        ui.onNodeWithText("Keyboard item 39").assertIsDisplayed()
        val before=ui.onNodeWithText("Text message").getUnclippedBoundsInRoot().bottom
        ui.runOnIdle {keyboardVisible=true}
        val composer=ui.onNodeWithText("Text message").getUnclippedBoundsInRoot()
        val newest=ui.onNodeWithText("Keyboard item 39").getUnclippedBoundsInRoot()
        org.junit.Assert.assertTrue("Composer should move above the keyboard", before-composer.bottom > 250.dp)
        org.junit.Assert.assertTrue("Latest message should remain above the composer", newest.bottom <= composer.top)
        ui.onNodeWithText("Keyboard item 39").assertIsDisplayed()
        capture("keyboard-insets.png")
    }
    @Test fun compactSimPickerShowsAndChangesSelectedSim() {
        val sims=listOf(Sim(10,"IR-MCI · SIM 1",1),Sim(20,"Irancell · SIM 2",2))
        var chosen by mutableIntStateOf(10)
        ui.setContent { NavaTheme(Preferences(appearance="dark",language="en")) { Surface { ComposerSimPicker(sims,chosen) {chosen=it} } } }
        ui.onNodeWithContentDescription("Choose SIM").performClick()
        ui.onNodeWithText("IR-MCI · SIM 1").assertExists()
        ui.onNodeWithText("Irancell · SIM 2").performClick()
        org.junit.Assert.assertEquals(20,chosen)
        ui.onNodeWithContentDescription("Choose SIM").performClick()
        ui.onNodeWithText("Irancell · SIM 2").assertExists()
    }
    @Test fun compactInboxTitleScrollsBackToTop() {
        val vm=model()
        vm.repo.messages.value=(0 until 40).map { i ->
            val address="0912" + i.toString().padStart(7, '0')
            Sms(1700L+i,address,"Compact message $i",System.currentTimeMillis()-i*60000L,0,1,true,-1,1,1700L+i)
        }
        ui.setContent { NavaTheme(Preferences(appearance="dark",language="en")) { Surface { Inbox(vm,"inbox",{}, {}) } } }
        ui.waitUntil(15000) {ui.onAllNodesWithText("Compact message 0").fetchSemanticsNodes().isNotEmpty()}
        val first=ui.onNodeWithText("Compact message 0").getUnclippedBoundsInRoot().top
        val second=ui.onNodeWithText("Compact message 1").getUnclippedBoundsInRoot().top
        org.junit.Assert.assertTrue("Rows should fit about seven or eight chats",second-first in 86.dp..104.dp)
        capture("inbox-medium-dark.png")
        ui.onNode(hasScrollAction()).performScrollToIndex(20)
        ui.onNodeWithText("Compact message 20").assertIsDisplayed()
        ui.onNodeWithText("Messages").performClick()
        ui.onNodeWithText("Compact message 0").assertIsDisplayed()
    }
    @Test fun unreadChatStartsAtFirstUnreadAndKeepsDividerAfterRead() {
        val vm=model()
        val address="09121234567"
        vm.repo.messages.value=(0 until 40).map { i ->
            Sms(1800L+i,address,"Unread item $i",i*60000L,0,1,i<25,-1,1,99)
        }
        ui.setContent {NavaTheme(Preferences(appearance="dark",language="en")) {Surface {ChatScreen(vm,Destination("chat",address))}}}
        ui.waitUntil(15000) {ui.onAllNodesWithText("New messages").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("Unread item 25").assertIsDisplayed()
        val marker=ui.onNodeWithText("New messages").getUnclippedBoundsInRoot()
        val firstUnread=ui.onNodeWithText("Unread item 25").getUnclippedBoundsInRoot()
        org.junit.Assert.assertTrue("Unread divider should precede the first unread message",marker.bottom <= firstUnread.top)
        val rootBounds=ui.onRoot().getUnclippedBoundsInRoot()
        org.junit.Assert.assertTrue("Unread messages should start near the top",marker.top < (rootBounds.bottom-rootBounds.top) * .55f)
        ui.onNodeWithText("Unread item 39").assertDoesNotExist()
        capture("unread-boundary.png")
        ui.runOnIdle {vm.repo.messages.value=vm.repo.messages.value.map {it.copy(read=true)}}
        ui.onNodeWithText("New messages").assertIsDisplayed()
        ui.onNodeWithText("Unread item 25").assertIsDisplayed()
    }
    @Test fun waitsForCompleteHistoryBeforeChoosingFirstUnread() {
        val vm=model()
        val address="09121234567"
        val all=(0 until 50).map { i -> Sms(1900L+i,address,"Loaded item $i",i*60000L,0,1,i<35,-1,1,99) }
        vm.repo.loading.value=true
        vm.repo.messages.value=all.takeLast(5)
        ui.setContent {NavaTheme(Preferences(appearance="dark",language="en")) {Surface {ChatScreen(vm,Destination("chat",address))}}}
        ui.onNodeWithText("New messages").assertDoesNotExist()
        ui.runOnIdle {vm.repo.messages.value=all;vm.repo.loading.value=false}
        ui.waitUntil(15000) {ui.onAllNodesWithText("New messages").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("Loaded item 35").assertIsDisplayed()
        ui.onNodeWithText("Loaded item 49").assertDoesNotExist()
    }
    @Test fun selectedSearchMessageTakesPriorityOverUnreadPosition() {
        val vm=model()
        val address="09121234567"
        vm.repo.messages.value=(0 until 40).map { i -> Sms(2000L+i,address,"Target item $i",i*60000L,0,1,i<25,-1,1,99) }
        ui.setContent {NavaTheme(Preferences(appearance="dark",language="en")) {Surface {ChatScreen(vm,Destination("chat",address,targetMessageId=2005L))}}}
        ui.waitUntil(15000) {ui.onAllNodesWithText("Target item 5").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("Target item 5").assertIsDisplayed()
        ui.onNodeWithText("Target item 39").assertDoesNotExist()
    }
    @Test fun modernDarkThemeRendersInbox() = renderTheme("modern","modern-dark.png")
    @Test fun gradientDarkThemeRendersInbox() = renderTheme("gradient","gradient-dark.png")
    @Test fun cleanLightThemeRendersInbox() = renderTheme("light","clean-light.png")
    private fun renderTheme(design:String,file:String) {
        val vm=model()
        val time=java.util.Calendar.getInstance().apply { set(11,11); set(12,23) }.timeInMillis
        vm.repo.messages.value=(0 until 20).map { i ->
            Sms(1700L+i,"0912"+i.toString().padStart(7,'0'),"Compact message $i",time-i*60000L,0,1,true,-1,1,1700L+i)
        }
        runBlocking {vm.settings.string("appearance",design);vm.settings.string("language","en")}
        ui.setContent {NavaRoot(vm,{}, {})}
        ui.waitUntil(15000) {ui.onAllNodesWithText("Compact message 0").fetchSemanticsNodes().isNotEmpty() && vm.preferences.value.appearance==design}
        capture(file)
    }
    @Test fun appearanceOffersAndPersistsNewThemes() {
        val vm=model()
        ui.setContent {NavaTheme(Preferences(appearance="dark",language="en")) {Surface {SettingsScreen(vm,"appearance",{}, {})}}}
        ui.onNodeWithText("Modern dark").performScrollTo().performClick()
        ui.waitUntil(15000) {ui.onNodeWithText("Modern dark").fetchSemanticsNode(); vm.preferences.value.appearance=="modern" || vm.error.value!=null}
        org.junit.Assert.assertNull(vm.error.value)
        ui.onNodeWithText("Gradient dark").performScrollTo().performClick()
        ui.waitUntil(15000) {ui.onNodeWithText("Modern dark").fetchSemanticsNode(); vm.preferences.value.appearance=="gradient" || vm.error.value!=null}
        org.junit.Assert.assertNull(vm.error.value)
    }
    @Test fun messageTimestampShowsActualTimeAndToggles() {
        val vm=model()
        val address="09121234567"
        val timestamp=java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR,-10); set(java.util.Calendar.HOUR_OF_DAY,9); set(java.util.Calendar.MINUTE,37) }.timeInMillis
        vm.repo.messages.value=listOf(Sms(2222,address,"Timestamp test message",timestamp,0,1,true,-1,1,2222))
        val label=java.text.SimpleDateFormat("HH:mm",java.util.Locale.getDefault()).format(java.util.Date(timestamp))
        ui.setContent { NavaTheme(Preferences(appearance="dark",language="en")) { Surface { ChatScreen(vm,Destination("chat",address)) } } }
        ui.waitUntil(15000) { ui.onAllNodesWithText("Timestamp test message").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(label).assertExists()
        ui.onNodeWithText("Timestamp test message").performClick()
        ui.onNodeWithText(label).assertDoesNotExist()
        ui.onNodeWithText("Timestamp test message").performClick()
        ui.onNodeWithText(label).assertExists()
    }
    @Test fun outgoingStatusIsAlignedToRightOfMessage() {
        val vm=model()
        val address="09121234567"
        vm.repo.messages.value=listOf(Sms(2223,address,"A message wide enough to check status alignment",System.currentTimeMillis(),0,2,true,0,1,2223))
        ui.setContent { NavaTheme(Preferences(appearance="dark",language="en")) { Surface { ChatScreen(vm,Destination("chat",address)) } } }
        ui.waitUntil(15000) { ui.onAllNodesWithText("Delivered").fetchSemanticsNodes().isNotEmpty() }
        val message=ui.onNodeWithText("A message wide enough to check status alignment").getUnclippedBoundsInRoot()
        val status=ui.onNodeWithText("Delivered").getUnclippedBoundsInRoot()
        org.junit.Assert.assertTrue("Delivery status should be on the right",(status.left.value + status.right.value) > (message.left.value + message.right.value))
    }
    private fun capture(name: String) {
        ui.runOnIdle {
            val view=ui.activity.window.decorView
            val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val file=File("build/previews/$name");file.parentFile!!.mkdirs()
            file.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        }
    }
}
