package com.sumberbarokah.adminapp

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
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
    fun mainActivity_launchesIntoFirstRunBootstrapSecurityGateWithOfficialIdentity() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("com.sumberbarokah.adminapp", appContext.packageName)
        assertEquals("com.sumberbarokah.adminapp", BuildConfig.APPLICATION_ID)
        assertTrue(appContext.getString(R.string.app_name).isNotBlank())

        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            composeTestRule.onAllNodes(hasTestTag("bootstrap_screen_scaffold"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("bootstrap_screen_scaffold").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bootstrap_title")
            .assertIsDisplayed()
            .assertTextEquals(appContext.getString(R.string.security_bootstrap_title))
        composeTestRule.onNodeWithTag("bootstrap_badge").assertIsDisplayed()
        composeTestRule.onNodeWithText(appContext.getString(R.string.security_bootstrap_badge))
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("bootstrap_pin_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bootstrap_pin_confirm_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bootstrap_submit_button").assertIsDisplayed()
    }
}
