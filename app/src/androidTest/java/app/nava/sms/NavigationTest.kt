package app.nava.sms

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    @Test fun inboxSpamSettingsAndComposerNavigate() {
        runBlocking {(ui.activity.application as NavaApp).settings.string("language","en")}
        ui.onNodeWithText("Messages").assertExists()
        ui.onNodeWithContentDescription("Messages menu").performClick()
        ui.onNodeWithText("Spam & blocked").performClick()
        ui.onNodeWithText("Spam and blocked").assertExists()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("Start chat").performClick()
        ui.onNodeWithText("New conversation").assertExists()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithContentDescription("Messages menu").performClick()
        ui.onNodeWithText("Settings").performClick()
        ui.onNodeWithText("Spam protection").performClick()
        ui.onNodeWithText("Filter new messages automatically").assertExists()
    }
}
