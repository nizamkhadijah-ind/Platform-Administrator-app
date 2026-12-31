package com.sumberbarokah.adminapp.app.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sumberbarokah.adminapp.R

/**
 * Lima tab utama navigasi aplikasi Platform Administrator sesuai urutan wajib:
 * 1. Dashboard
 * 2. Aktivasi
 * 3. Data Induk
 * 4. Langganan
 * 5. Lainnya
 */
enum class MainTab(
    val rootDestination: AppDestination,
    val labelResId: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    DASHBOARD(
        rootDestination = AppDestination.DASHBOARD,
        labelResId = R.string.nav_tab_dashboard,
        selectedIcon = Icons.Filled.Dashboard,
        unselectedIcon = Icons.Outlined.Dashboard,
        testTag = "nav_tab_dashboard",
    ),
    ACTIVATION(
        rootDestination = AppDestination.ACTIVATION,
        labelResId = R.string.nav_tab_activation,
        selectedIcon = Icons.Filled.QrCodeScanner,
        unselectedIcon = Icons.Outlined.QrCodeScanner,
        testTag = "nav_tab_activation",
    ),
    MASTER_DATA(
        rootDestination = AppDestination.MASTER_DATA,
        labelResId = R.string.nav_tab_master_data,
        selectedIcon = Icons.Filled.FolderCopy,
        unselectedIcon = Icons.Outlined.FolderCopy,
        testTag = "nav_tab_master_data",
    ),
    SUBSCRIPTIONS(
        rootDestination = AppDestination.SUBSCRIPTIONS_HUB,
        labelResId = R.string.nav_tab_subscriptions,
        selectedIcon = Icons.Filled.CreditCard,
        unselectedIcon = Icons.Outlined.CreditCard,
        testTag = "nav_tab_subscriptions",
    ),
    MORE(
        rootDestination = AppDestination.MORE,
        labelResId = R.string.nav_tab_more,
        selectedIcon = Icons.Filled.GridView,
        unselectedIcon = Icons.Outlined.GridView,
        testTag = "nav_tab_more",
    ),
}

enum class AppDestination(
    val isTopLevel: Boolean,
) {
    // 5 Halaman utama navigasi
    DASHBOARD(isTopLevel = true),
    ACTIVATION(isTopLevel = true),
    MASTER_DATA(isTopLevel = true),
    SUBSCRIPTIONS_HUB(isTopLevel = true),
    MORE(isTopLevel = true),

    // Sub-halaman Data Induk
    PRODUCTS(isTopLevel = false),
    TENANTS(isTopLevel = false),
    DEVICES(isTopLevel = false),
    PLANS(isTopLevel = false),

    // Sub-halaman Langganan
    SUBSCRIPTIONS(isTopLevel = false),
    PAYMENTS(isTopLevel = false),

    // Sub-halaman Lainnya
    CREDITS(isTopLevel = false),
    LICENSES(isTopLevel = false),
    AUDIT(isTopLevel = false),
    BACKUP(isTopLevel = false),
    SECURITY_SETTINGS(isTopLevel = false),
    ;

    val parentTab: MainTab
        get() = when (this) {
            DASHBOARD -> MainTab.DASHBOARD
            ACTIVATION -> MainTab.ACTIVATION
            MASTER_DATA, PRODUCTS, TENANTS, DEVICES, PLANS -> MainTab.MASTER_DATA
            SUBSCRIPTIONS_HUB, SUBSCRIPTIONS, PAYMENTS -> MainTab.SUBSCRIPTIONS
            MORE, CREDITS, LICENSES, AUDIT, BACKUP, SECURITY_SETTINGS -> MainTab.MORE
        }
}

enum class MoreCategory {
    PARTNER_OPERATIONS,
    SECURITY_MAINTENANCE,
}

@Stable
class MainNavigationState(
    initialTabHistory: List<MainTab> = listOf(MainTab.DASHBOARD),
    initialSubPageStack: List<AppDestination> = emptyList(),
    initialExpandedMoreCategory: MoreCategory? = null,
) {
    var tabHistory: List<MainTab> by mutableStateOf(
        initialTabHistory.ifEmpty { listOf(MainTab.DASHBOARD) },
    )
        private set

    var subPageStack: List<AppDestination> by mutableStateOf(
        initialSubPageStack.filter { !it.isTopLevel },
    )
        private set

    var expandedMoreCategory: MoreCategory? by mutableStateOf(initialExpandedMoreCategory)
        private set

    val activeTab: MainTab
        get() = tabHistory.last()

    val currentDestination: AppDestination
        get() = subPageStack.lastOrNull() ?: activeTab.rootDestination

    val activeParentTab: MainTab
        get() = currentDestination.parentTab

    val isTopLevelVisible: Boolean
        get() = subPageStack.isEmpty()

    val canNavigateBack: Boolean
        get() = subPageStack.isNotEmpty() || tabHistory.size > 1

    fun selectTab(tab: MainTab) {
        if (subPageStack.isEmpty() && activeTab == tab) return
        subPageStack = emptyList()
        tabHistory = buildList {
            addAll(tabHistory.filterNot { it == tab })
            add(tab)
        }
    }

    fun openSubPage(destination: AppDestination) {
        if (destination.isTopLevel) {
            val matchingTab = MainTab.entries.firstOrNull { it.rootDestination == destination }
            if (matchingTab != null) {
                selectTab(matchingTab)
            }
            return
        }
        if (subPageStack.lastOrNull() == destination) return
        subPageStack = subPageStack + destination
    }

    fun navigateBack(): Boolean {
        if (subPageStack.isNotEmpty()) {
            subPageStack = subPageStack.dropLast(1)
            return true
        }
        if (tabHistory.size > 1) {
            tabHistory = tabHistory.dropLast(1)
            return true
        }
        return false
    }

    /**
     * Accordion: maksimal satu kategori pada menu Lainnya yang terbuka pada satu waktu.
     */
    fun toggleMoreCategory(category: MoreCategory) {
        expandedMoreCategory = if (expandedMoreCategory == category) null else category
    }

    companion object {
        val Saver: Saver<MainNavigationState, Any> = listSaver(
            save = { state ->
                listOf(
                    state.tabHistory.joinToString(",") { it.name },
                    state.subPageStack.joinToString(",") { it.name },
                    state.expandedMoreCategory?.name.orEmpty(),
                )
            },
            restore = { saved ->
                val rawTabs = (saved.getOrNull(0) as? String).orEmpty()
                val tabs = rawTabs.split(",")
                    .filter { it.isNotBlank() }
                    .mapNotNull { name -> MainTab.entries.firstOrNull { it.name == name } }
                    .ifEmpty { listOf(MainTab.DASHBOARD) }

                val rawSubPages = (saved.getOrNull(1) as? String).orEmpty()
                val subPages = rawSubPages.split(",")
                    .filter { it.isNotBlank() }
                    .mapNotNull { name -> AppDestination.entries.firstOrNull { it.name == name && !it.isTopLevel } }

                val rawExpanded = (saved.getOrNull(2) as? String).orEmpty()
                val expanded = rawExpanded.takeIf { it.isNotBlank() }
                    ?.let { name -> MoreCategory.entries.firstOrNull { it.name == name } }

                MainNavigationState(
                    initialTabHistory = tabs,
                    initialSubPageStack = subPages,
                    initialExpandedMoreCategory = expanded,
                )
            },
        )
    }
}

@Composable
fun rememberMainNavigationState(): MainNavigationState =
    rememberSaveable(saver = MainNavigationState.Saver) {
        MainNavigationState()
    }

/**
 * Kerangka navigasi adaptif permanen Platform Administrator:
 * - Ponsel (`maxWidth < 840.dp`): Bottom Navigation Bar M3 (5 item) selalu terlihat pada
 *   halaman utama, subkategori, daftar, detail, dan formulir.
 * - Tablet (`maxWidth >= 840.dp`): Navigation Rail di sisi kiri (5 item) tetap terlihat
 *   pada halaman utama maupun halaman turunan.
 * - Indikator tab aktif selalu mengikuti kategori induk halaman yang sedang dibuka.
 * - Layar kunci aplikasi / autentikasi berada di luar shell ini (`SecurityGateHost`).
 */
@Composable
fun AdminNavigationShell(
    navState: MainNavigationState,
    modifier: Modifier = Modifier,
    content: @Composable (AppDestination) -> Unit,
) {
    val destination = navState.currentDestination
    val highlightedTab = navState.activeParentTab

    // Sub-halaman dan QrScannerScreen memiliki BackHandler internal masing-masing.
    // BackHandler di sini hanya aktif untuk tab utama selain Aktivasi agar BackupScreen
    // tetap dapat memblokir tombol kembali saat proses restore sedang berjalan.
    val enableRootBackHandler = navState.isTopLevelVisible &&
        destination != AppDestination.ACTIVATION &&
        navState.canNavigateBack
    BackHandler(enabled = enableRootBackHandler) {
        navState.navigateBack()
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val useRail = maxWidth >= 840.dp

        if (useRail) {
            Row(modifier = Modifier.fillMaxSize()) {
                AdminNavigationRail(
                    activeTab = highlightedTab,
                    onSelectTab = navState::selectTab,
                )
                VerticalDivider(color = MaterialTheme.colorScheme.outline)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)),
                ) {
                    content(destination)
                }
            }
        } else {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                contentWindowInsets = WindowInsets.navigationBars,
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    AdminBottomNavigationBar(
                        activeTab = highlightedTab,
                        onSelectTab = navState::selectTab,
                    )
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding),
                ) {
                    content(destination)
                }
            }
        }
    }
}

@Composable
private fun AdminBottomNavigationBar(
    activeTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_bottom_nav_bar"),
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            windowInsets = WindowInsets.navigationBars,
        ) {
            MainTab.entries.forEach { tab ->
                val selected = tab == activeTab
                val label = stringResource(id = tab.labelResId)
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelectTab(tab) },
                    icon = {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = label,
                            modifier = Modifier.size(22.dp),
                        )
                    },
                    label = {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                letterSpacing = 0.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    alwaysShowLabel = true,
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    modifier = Modifier.testTag(tab.testTag),
                )
            }
        }
    }
}

@Composable
private fun AdminNavigationRail(
    activeTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
) {
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surface,
        windowInsets = WindowInsets.safeDrawing,
        modifier = Modifier
            .fillMaxHeight()
            .testTag("admin_navigation_rail"),
    ) {
        Spacer(modifier = Modifier.weight(0.15f))
        MainTab.entries.forEach { tab ->
            val selected = tab == activeTab
            val label = stringResource(id = tab.labelResId)
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectTab(tab) },
                icon = {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = label,
                        modifier = Modifier.size(22.dp),
                    )
                },
                label = {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            letterSpacing = 0.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                alwaysShowLabel = true,
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                modifier = Modifier.testTag(tab.testTag),
            )
        }
        Spacer(modifier = Modifier.weight(1f))
    }
}
