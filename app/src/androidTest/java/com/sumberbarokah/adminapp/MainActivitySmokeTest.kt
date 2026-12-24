package com.sumberbarokah.adminapp

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sumberbarokah.adminapp.app.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivitySmokeTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainActivity_rendersFoundationRootOfflineStatusAndIdentity() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("com.sumberbarokah.adminapp", appContext.packageName)
        assertEquals("com.sumberbarokah.adminapp", BuildConfig.APPLICATION_ID)
        assertTrue(appContext.getString(R.string.app_name).isNotBlank())

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("foundation_root_scaffold").assertIsDisplayed()
        composeTestRule.onNodeWithTag("foundation_top_title")
            .assertIsDisplayed()
            .assertTextEquals(appContext.getString(R.string.app_full_title))
        composeTestRule.onNodeWithTag("offline_status_badge").assertIsDisplayed()
        composeTestRule.onNodeWithText(appContext.getString(R.string.foundation_badge_offline))
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("foundation_status_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("foundation_card_title")
            .assertIsDisplayed()
            .assertTextEquals(appContext.getString(R.string.foundation_card_title))
        composeTestRule.onNodeWithTag("foundation_application_id")
            .assertIsDisplayed()
            .assertTextEquals("com.sumberbarokah.adminapp")
    }
}
