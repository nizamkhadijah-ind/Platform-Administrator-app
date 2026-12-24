package com.sumberbarokah.adminapp

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sumberbarokah.adminapp.app.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivitySmokeTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun appContext_usesOfficialApplicationIdAndRendersRoot() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("com.sumberbarokah.adminapp", appContext.packageName)

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("foundation_status_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("foundation_application_id")
            .assertIsDisplayed()
            .assertTextEquals("com.sumberbarokah.adminapp")
    }
}
