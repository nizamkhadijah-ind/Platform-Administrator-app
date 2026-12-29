package com.sumberbarokah.adminapp

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.app.di.AppFoundationInfo
import com.sumberbarokah.adminapp.app.navigation.AdminNavigationShell
import com.sumberbarokah.adminapp.app.navigation.AppDestination
import com.sumberbarokah.adminapp.app.navigation.MainNavigationState
import com.sumberbarokah.adminapp.app.navigation.MainTab
import com.sumberbarokah.adminapp.app.navigation.MasterDataHubScreen
import com.sumberbarokah.adminapp.app.navigation.MoreCategory
import com.sumberbarokah.adminapp.app.navigation.MoreHubScreen
import com.sumberbarokah.adminapp.app.navigation.SubscriptionsHubScreen
import com.sumberbarokah.adminapp.app.navigation.rememberMainNavigationState
import com.sumberbarokah.adminapp.core.ui.theme.AdminAppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MainNavigationRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val appInfo = AppFoundationInfo(
        applicationId = "com.sumberbarokah.adminapp",
        versionName = "0.1.0",
        versionCode = 1,
    )

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h800dp")
    fun `bottom navigation shows five tabs in mandatory order on phone width`() {
        composeRule.setContent {
            AdminAppTheme {
                val navState = rememberMainNavigationState()
                Box(modifier = Modifier.width(360.dp)) {
                    AdminNavigationShell(navState = navState) { destination ->
                        Text(
                            text = destination.name,
                            modifier = Modifier.testTag("screen_${destination.name}"),
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("admin_bottom_nav_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_navigation_rail").assertDoesNotExist()
        composeRule.onNodeWithTag("screen_DASHBOARD").assertIsDisplayed()

        val dashboardBounds = composeRule.onNodeWithTag("nav_tab_dashboard").assertIsSelected().getUnclippedBoundsInRoot()
        val activationBounds = composeRule.onNodeWithTag("nav_tab_activation").assertIsNotSelected().getUnclippedBoundsInRoot()
        val masterDataBounds = composeRule.onNodeWithTag("nav_tab_master_data").assertIsNotSelected().getUnclippedBoundsInRoot()
        val subscriptionsBounds = composeRule.onNodeWithTag("nav_tab_subscriptions").assertIsNotSelected().getUnclippedBoundsInRoot()
        val moreBounds = composeRule.onNodeWithTag("nav_tab_more").assertIsNotSelected().getUnclippedBoundsInRoot()

        assertTrue(dashboardBounds.left < activationBounds.left)
        assertTrue(activationBounds.left < masterDataBounds.left)
        assertTrue(masterDataBounds.left < subscriptionsBounds.left)
        assertTrue(subscriptionsBounds.left < moreBounds.left)

        composeRule.onNodeWithText("Beranda").assertIsDisplayed()
        composeRule.onNodeWithText("Aktivasi").assertIsDisplayed()
        composeRule.onNodeWithText("Data Induk").assertIsDisplayed()
        composeRule.onNodeWithText("Langganan").assertIsDisplayed()
        composeRule.onNodeWithText("Lainnya").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w960dp-h1000dp")
    fun `tablet width switches bottom bar to navigation rail with five tabs`() {
        composeRule.setContent {
            AdminAppTheme {
                val navState = rememberMainNavigationState()
                Box(modifier = Modifier.width(960.dp)) {
                    AdminNavigationShell(navState = navState) { destination ->
                        Text(
                            text = destination.name,
                            modifier = Modifier.testTag("screen_${destination.name}"),
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("admin_navigation_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_bottom_nav_bar").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_tab_dashboard").assertIsSelected()
        composeRule.onNodeWithTag("nav_tab_more").performClick()
        composeRule.onNodeWithTag("nav_tab_more").assertIsSelected()
        composeRule.onNodeWithTag("screen_MORE").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w960dp-h1000dp")
    fun `tablet navigation rail remains visible on subpages and highlights parent category`() {
        lateinit var capturedNavState: MainNavigationState
        composeRule.setContent {
            AdminAppTheme {
                val navState = rememberMainNavigationState()
                capturedNavState = navState
                Box(modifier = Modifier.width(960.dp)) {
                    AdminNavigationShell(navState = navState) { destination ->
                        Text(
                            text = destination.name,
                            modifier = Modifier.testTag("detail_${destination.name}"),
                        )
                    }
                }
            }
        }

        // Buka Daftar Produk langsung dari Beranda -> rail tetap tampil, Data Induk tersorot
        composeRule.runOnIdle { capturedNavState.openSubPage(AppDestination.PRODUCTS) }
        composeRule.onNodeWithTag("detail_PRODUCTS").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_navigation_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_master_data").assertIsSelected()
        composeRule.onNodeWithTag("nav_tab_dashboard").assertIsNotSelected()

        // Buka Pembayaran -> rail tetap tampil, Langganan tersorot
        composeRule.runOnIdle { capturedNavState.openSubPage(AppDestination.PAYMENTS) }
        composeRule.onNodeWithTag("detail_PAYMENTS").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_navigation_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_subscriptions").assertIsSelected()

        // Buka Riwayat Aktivitas -> rail tetap tampil, Lainnya tersorot
        composeRule.runOnIdle { capturedNavState.openSubPage(AppDestination.AUDIT) }
        composeRule.onNodeWithTag("detail_AUDIT").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_navigation_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_more").assertIsSelected()

        // Kembali ke halaman sebelumnya mengembalikan sorotan tab induk
        composeRule.runOnIdle { assertTrue(capturedNavState.navigateBack()) }
        composeRule.onNodeWithTag("detail_PAYMENTS").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_subscriptions").assertIsSelected()
    }

    @Test
    fun `master data and subscriptions hubs expose exact grouped menus and separation notice`() {
        val opened = mutableListOf<AppDestination>()
        composeRule.setContent {
            AdminAppTheme {
                val navState = rememberMainNavigationState()
                AdminNavigationShell(navState = navState) { destination ->
                    when (destination) {
                        AppDestination.DASHBOARD -> Text("Dashboard Root", modifier = Modifier.testTag("screen_DASHBOARD"))
                        AppDestination.MASTER_DATA -> MasterDataHubScreen(
                            onOpenProducts = { opened += AppDestination.PRODUCTS; navState.openSubPage(AppDestination.PRODUCTS) },
                            onOpenTenants = { opened += AppDestination.TENANTS; navState.openSubPage(AppDestination.TENANTS) },
                            onOpenDevices = { opened += AppDestination.DEVICES; navState.openSubPage(AppDestination.DEVICES) },
                            onOpenPlans = { opened += AppDestination.PLANS; navState.openSubPage(AppDestination.PLANS) },
                            onLockApp = {},
                        )
                        AppDestination.SUBSCRIPTIONS_HUB -> SubscriptionsHubScreen(
                            onOpenSubscriptions = { opened += AppDestination.SUBSCRIPTIONS; navState.openSubPage(AppDestination.SUBSCRIPTIONS) },
                            onOpenPayments = { opened += AppDestination.PAYMENTS; navState.openSubPage(AppDestination.PAYMENTS) },
                            onLockApp = {},
                        )
                        else -> Text(destination.name, modifier = Modifier.testTag("detail_${destination.name}"))
                    }
                }
            }
        }

        composeRule.onNodeWithTag("nav_tab_master_data").performClick()
        composeRule.onNodeWithTag("hub_item_products").assertIsDisplayed()
        composeRule.onNodeWithTag("hub_item_tenants").assertIsDisplayed()
        composeRule.onNodeWithTag("hub_item_devices").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("hub_item_plans").performScrollTo().assertIsDisplayed()

        // Sub-halaman tetap menampilkan bottom navigation bar dan menyorot tab induk
        composeRule.onNodeWithTag("hub_item_products").performClick()
        composeRule.onNodeWithTag("detail_PRODUCTS").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_bottom_nav_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_master_data").assertIsSelected()
        composeRule.onNodeWithTag("nav_tab_dashboard").assertIsNotSelected()

        composeRule.runOnIdle { assertEquals(listOf(AppDestination.PRODUCTS), opened) }
    }

    @Test
    fun `more hub accordion allows at most one expanded category at a time`() {
        val opened = mutableListOf<AppDestination>()
        composeRule.setContent {
            AdminAppTheme {
                val navState = androidx.compose.runtime.remember {
                    MainNavigationState(
                        initialTabHistory = listOf(MainTab.DASHBOARD, MainTab.MORE),
                    )
                }
                MoreHubScreen(
                    appInfo = appInfo,
                    expandedCategory = navState.expandedMoreCategory,
                    onToggleCategory = navState::toggleMoreCategory,
                    onOpenCredits = { opened += AppDestination.CREDITS },
                    onOpenLicenses = { opened += AppDestination.LICENSES },
                    onOpenAudit = { opened += AppDestination.AUDIT },
                    onOpenBackup = { opened += AppDestination.BACKUP },
                    onOpenSecuritySettings = {},
                    onLockApp = {},
                )
            }
        }

        // Default kedua kategori tertutup
        composeRule.onNodeWithTag("hub_item_credits").assertDoesNotExist()
        composeRule.onNodeWithTag("hub_item_licenses").assertDoesNotExist()

        // Buka Operasional Mitra
        composeRule.onNodeWithTag("more_category_partner_header").performClick()
        composeRule.onNodeWithTag("hub_item_credits").assertIsDisplayed()
        composeRule.onNodeWithTag("hub_item_licenses").assertDoesNotExist()

        // Buka Keamanan & Pemeliharaan -> Operasional Mitra otomatis tertutup
        composeRule.onNodeWithTag("more_category_security_header").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hub_item_credits").assertDoesNotExist()
        composeRule.onNodeWithTag("hub_item_licenses").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("hub_item_audit").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("hub_item_backup").performScrollTo().assertIsDisplayed()

        // Tutup Keamanan & Pemeliharaan
        composeRule.onNodeWithTag("more_category_security_header").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hub_item_licenses").assertDoesNotExist()
    }

    @Test
    fun `switching tabs preserves unsaved form state with SaveableStateHolder`() {
        composeRule.setContent {
            AdminAppTheme {
                val navState = rememberMainNavigationState()
                val stateHolder = rememberSaveableStateHolder()
                AdminNavigationShell(navState = navState) { destination ->
                    stateHolder.SaveableStateProvider(key = destination.name) {
                        when (destination) {
                            AppDestination.DASHBOARD -> Text("Beranda", modifier = Modifier.testTag("screen_DASHBOARD"))
                            AppDestination.ACTIVATION -> {
                                var draft by rememberSaveable { mutableStateOf("") }
                                OutlinedTextField(
                                    value = draft,
                                    onValueChange = { draft = it },
                                    label = { Text("Nama Outlet") },
                                    modifier = Modifier.testTag("draft_outlet_input"),
                                )
                            }
                            else -> Text(destination.name)
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithTag("nav_tab_activation").performClick()
        composeRule.onNodeWithTag("draft_outlet_input").performTextInput("Toko Melati")
        composeRule.onNodeWithTag("draft_outlet_input").assertTextContains("Toko Melati")

        // Pindah ke Dashboard lalu kembali ke Aktivasi
        composeRule.onNodeWithTag("nav_tab_dashboard").performClick()
        composeRule.onNodeWithTag("screen_DASHBOARD").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_activation").performClick()

        // Formulir yang belum disimpan tetap utuh
        composeRule.onNodeWithTag("draft_outlet_input").assertTextContains("Toko Melati")
    }

    @Test
    fun `navigation state back stack and saver preserve history accurately`() {
        val state = MainNavigationState()
        assertEquals(AppDestination.DASHBOARD, state.currentDestination)
        assertFalse(state.canNavigateBack)
        assertTrue(state.isTopLevelVisible)

        state.selectTab(MainTab.MASTER_DATA)
        state.selectTab(MainTab.SUBSCRIPTIONS)
        state.openSubPage(AppDestination.PAYMENTS)

        assertEquals(AppDestination.PAYMENTS, state.currentDestination)
        assertEquals(MainTab.SUBSCRIPTIONS, state.activeParentTab)
        assertFalse(state.isTopLevelVisible)
        assertTrue(state.canNavigateBack)

        state.toggleMoreCategory(MoreCategory.PARTNER_OPERATIONS)
        assertEquals(MoreCategory.PARTNER_OPERATIONS, state.expandedMoreCategory)
        state.toggleMoreCategory(MoreCategory.SECURITY_MAINTENANCE)
        assertEquals(MoreCategory.SECURITY_MAINTENANCE, state.expandedMoreCategory)

        // Simulasi rotasi / Saver round-trip
        val saved = with(MainNavigationState.Saver) {
            val scope = androidx.compose.runtime.saveable.SaverScope { true }
            scope.save(state)
        }
        val restored = MainNavigationState.Saver.restore(saved!!)!!
        assertEquals(AppDestination.PAYMENTS, restored.currentDestination)
        assertEquals(MainTab.SUBSCRIPTIONS, restored.activeTab)
        assertEquals(MainTab.SUBSCRIPTIONS, restored.activeParentTab)
        assertEquals(MoreCategory.SECURITY_MAINTENANCE, restored.expandedMoreCategory)

        // Back stack popping order
        assertTrue(restored.navigateBack())
        assertEquals(AppDestination.SUBSCRIPTIONS_HUB, restored.currentDestination)
        assertTrue(restored.isTopLevelVisible)

        assertTrue(restored.navigateBack())
        assertEquals(AppDestination.MASTER_DATA, restored.currentDestination)

        assertTrue(restored.navigateBack())
        assertEquals(AppDestination.DASHBOARD, restored.currentDestination)
        assertFalse(restored.canNavigateBack)
        assertFalse(restored.navigateBack())

        restored.toggleMoreCategory(MoreCategory.SECURITY_MAINTENANCE)
        assertNull(restored.expandedMoreCategory)
    }

    @Test
    fun `subscriptions hub displays payment verification separation notice`() {
        composeRule.setContent {
            AdminAppTheme {
                SubscriptionsHubScreen(
                    onOpenSubscriptions = {},
                    onOpenPayments = {},
                    onLockApp = {},
                )
            }
        }

        composeRule.onNodeWithTag("hub_item_subscriptions").assertIsDisplayed()
        composeRule.onNodeWithTag("hub_item_payments").assertIsDisplayed()
        composeRule.onNodeWithTag("subscriptions_hub_verification_notice").assertIsDisplayed()
    }
}
