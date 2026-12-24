package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.app.di.AppModule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FoundationSmokeTest {

    @Test
    fun applicationIdentity_matchesOfficialAdminAppId() {
        assertEquals("com.sumberbarokah.adminapp", BuildConfig.APPLICATION_ID)
        assertNotEquals("com.sumberbarokah.parfummatrix", BuildConfig.APPLICATION_ID)
        assertNotEquals("com.sumberbarokah.zamira", BuildConfig.APPLICATION_ID)
    }

    @Test
    fun appModule_providesValidFoundationInfo() {
        val info = AppModule.provideAppFoundationInfo()

        assertEquals("com.sumberbarokah.adminapp", info.applicationId)
        assertTrue(info.versionName.isNotBlank())
        assertTrue(info.versionCode > 0)
    }
}
