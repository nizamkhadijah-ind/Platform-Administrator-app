package com.sumberbarokah.adminapp

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.sumberbarokah.adminapp.app.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FoundationSmokeTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun applicationIdentity_matchesOfficialAdminAppId() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("com.sumberbarokah.adminapp", context.packageName)
        assertEquals("com.sumberbarokah.adminapp", BuildConfig.APPLICATION_ID)
        assertTrue(context.getString(R.string.app_name).isNotBlank())
    }

    @Test
    fun mainActivity_launchesWithHiltAndComposeMaterial3Root() {
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("foundation_root_scaffold").assertIsDisplayed()
        composeTestRule.onNodeWithTag("foundation_top_title").assertIsDisplayed()
        composeTestRule.onNodeWithTag("offline_status_badge").assertIsDisplayed()
        composeTestRule.onNodeWithTag("foundation_status_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("foundation_application_id")
            .assertIsDisplayed()
            .assertTextEquals("com.sumberbarokah.adminapp")
    }
}
