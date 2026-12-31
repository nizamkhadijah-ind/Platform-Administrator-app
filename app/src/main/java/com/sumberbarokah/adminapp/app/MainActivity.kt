package com.sumberbarokah.adminapp.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumberbarokah.adminapp.app.di.AppFoundationInfo
import com.sumberbarokah.adminapp.app.navigation.AdminNavigationShell
import com.sumberbarokah.adminapp.app.navigation.AppDestination
import com.sumberbarokah.adminapp.app.navigation.MainTab
import com.sumberbarokah.adminapp.app.navigation.MasterDataHubScreen
import com.sumberbarokah.adminapp.app.navigation.MoreHubScreen
import com.sumberbarokah.adminapp.app.navigation.SubscriptionsHubScreen
import com.sumberbarokah.adminapp.app.navigation.rememberMainNavigationState
import com.sumberbarokah.adminapp.core.ui.theme.AdminAppTheme
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.LicenseStatus
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.feature.audit.AuditScreen
import com.sumberbarokah.adminapp.feature.audit.AuditViewModel
import com.sumberbarokah.adminapp.feature.backup.BackupScreen
import com.sumberbarokah.adminapp.feature.backup.BackupViewModel
import com.sumberbarokah.adminapp.feature.credits.CreditsScreen
import com.sumberbarokah.adminapp.feature.credits.CreditsViewModel
import com.sumberbarokah.adminapp.feature.dashboard.DashboardScreen
import com.sumberbarokah.adminapp.feature.dashboard.DashboardViewModel
import com.sumberbarokah.adminapp.feature.devices.DevicesScreen
import com.sumberbarokah.adminapp.feature.devices.DevicesViewModel
import com.sumberbarokah.adminapp.feature.licenses.LicensesScreen
import com.sumberbarokah.adminapp.feature.licenses.LicensesViewModel
import com.sumberbarokah.adminapp.feature.payments.PaymentsScreen
import com.sumberbarokah.adminapp.feature.payments.PaymentsViewModel
import com.sumberbarokah.adminapp.feature.plans.PlansScreen
import com.sumberbarokah.adminapp.feature.plans.PlansViewModel
import com.sumberbarokah.adminapp.feature.products.ProductsScreen
import com.sumberbarokah.adminapp.feature.products.ProductsViewModel
import com.sumberbarokah.adminapp.feature.qrissuer.QrScannerScreen
import com.sumberbarokah.adminapp.feature.qrissuer.QrScannerViewModel
import com.sumberbarokah.adminapp.feature.security.SecurityGateHost
import com.sumberbarokah.adminapp.feature.security.SecuritySettingsScreen
import com.sumberbarokah.adminapp.feature.security.SecurityViewModel
import com.sumberbarokah.adminapp.feature.subscriptions.SubscriptionsScreen
import com.sumberbarokah.adminapp.feature.subscriptions.SubscriptionsViewModel
import com.sumberbarokah.adminapp.feature.tenants.TenantsScreen
import com.sumberbarokah.adminapp.feature.tenants.TenantsViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var appFoundationInfo: AppFoundationInfo

    private val securityViewModel: SecurityViewModel by viewModels()
    private val productsViewModel: ProductsViewModel by viewModels()
    private val tenantsViewModel: TenantsViewModel by viewModels()
    private val devicesViewModel: DevicesViewModel by viewModels()
    private val plansViewModel: PlansViewModel by viewModels()
    private val subscriptionsViewModel: SubscriptionsViewModel by viewModels()
    private val paymentsViewModel: PaymentsViewModel by viewModels()
    private val creditsViewModel: CreditsViewModel by viewModels()
    private val qrScannerViewModel: QrScannerViewModel by viewModels()
    private val dashboardViewModel: DashboardViewModel by viewModels()
    private val licensesViewModel: LicensesViewModel by viewModels()
    private val auditViewModel: AuditViewModel by viewModels()
    private val backupViewModel: BackupViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AdminAppTheme {
                val navState = rememberMainNavigationState()
                val saveableStateHolder = rememberSaveableStateHolder()

                val securityUiState by securityViewModel.uiState.collectAsStateWithLifecycle()

                SecurityGateHost(
                    viewModel = securityViewModel,
                ) { _, onLockApp ->
                    val navigateToSecuritySettings = {
                        securityViewModel.refreshPosTrustedKeyVerification()
                        navState.openSubPage(AppDestination.SECURITY_SETTINGS)
                    }
                    AdminNavigationShell(navState = navState) { destination ->
                        saveableStateHolder.SaveableStateProvider(key = destination.name) {
                            when (destination) {
                                AppDestination.DASHBOARD -> DashboardScreen(
                                    viewModel = dashboardViewModel,
                                    onNavigateBack = { navState.navigateBack() },
                                    onLockApp = onLockApp,
                                    showBackButton = false,
                                    onOpenSecuritySettings = navigateToSecuritySettings,
                                    onOpenAudit = { navState.openSubPage(AppDestination.AUDIT) },
                                    onOpenProducts = { navState.openSubPage(AppDestination.PRODUCTS) },
                                    onOpenQrScanner = { navState.selectTab(MainTab.ACTIVATION) },
                                    onOpenPendingActivations = {
                                        devicesViewModel.updateStatusFilter(DeviceStatus.PENDING)
                                        navState.openSubPage(AppDestination.DEVICES)
                                    },
                                    onOpenPendingPayments = {
                                        paymentsViewModel.onStatusFilterSelected(PaymentStatus.PENDING_VERIFICATION)
                                        navState.openSubPage(AppDestination.PAYMENTS)
                                    },
                                    onOpenProblemSubscriptions = { targetStatus ->
                                        subscriptionsViewModel.updateStatusFilter(targetStatus)
                                        navState.openSubPage(AppDestination.SUBSCRIPTIONS)
                                    },
                                    onOpenSuspendedLicenses = {
                                        licensesViewModel.updateStatusFilter(LicenseStatus.SUSPENDED)
                                        navState.openSubPage(AppDestination.LICENSES)
                                    },
                                )

                                AppDestination.ACTIVATION -> QrScannerScreen(
                                    viewModel = qrScannerViewModel,
                                    onNavigateBack = { navState.navigateBack() },
                                    onLockApp = onLockApp,
                                    showBackButton = false,
                                )

                                AppDestination.MASTER_DATA -> MasterDataHubScreen(
                                    onOpenProducts = { navState.openSubPage(AppDestination.PRODUCTS) },
                                    onOpenTenants = { navState.openSubPage(AppDestination.TENANTS) },
                                    onOpenDevices = { navState.openSubPage(AppDestination.DEVICES) },
                                    onOpenPlans = { navState.openSubPage(AppDestination.PLANS) },
                                    onLockApp = onLockApp,
                                )

                                AppDestination.SUBSCRIPTIONS_HUB -> SubscriptionsHubScreen(
                                    onOpenSubscriptions = { navState.openSubPage(AppDestination.SUBSCRIPTIONS) },
                                    onOpenPayments = { navState.openSubPage(AppDestination.PAYMENTS) },
                                    onLockApp = onLockApp,
                                )

                                AppDestination.MORE -> MoreHubScreen(
                                    appInfo = appFoundationInfo,
                                    expandedCategory = navState.expandedMoreCategory,
                                    onToggleCategory = navState::toggleMoreCategory,
                                    onOpenCredits = { navState.openSubPage(AppDestination.CREDITS) },
                                    onOpenLicenses = { navState.openSubPage(AppDestination.LICENSES) },
                                    onOpenAudit = { navState.openSubPage(AppDestination.AUDIT) },
                                    onOpenBackup = { navState.openSubPage(AppDestination.BACKUP) },
                                    onOpenSecuritySettings = navigateToSecuritySettings,
                                    onLockApp = onLockApp,
                                )

                                AppDestination.PRODUCTS -> ProductsScreen(
                                    viewModel = productsViewModel,
                                    onNavigateBack = { navState.navigateBack() },
                                    onLockApp = onLockApp,
                                )

                                AppDestination.TENANTS -> TenantsScreen(
                                    viewModel = tenantsViewModel,
                                    onNavigateBack = { navState.navigateBack() },
                                    onLockApp = onLockApp,
                                )

                                AppDestination.DEVICES -> DevicesScreen(
                                    viewModel = devicesViewModel,
                                    onNavigateBack = { navState.navigateBack() },
                                    onLockApp = onLockApp,
                                )

                                AppDestination.PLANS -> PlansScreen(
                                    viewModel = plansViewModel,
                                    onNavigateBack = { navState.navigateBack() },
                                    onLockApp = onLockApp,
                                    onOpenSubscriptions = { navState.openSubPage(AppDestination.SUBSCRIPTIONS) },
                                )

                                AppDestination.SUBSCRIPTIONS -> SubscriptionsScreen(
                                    viewModel = subscriptionsViewModel,
                                    onNavigateBack = { navState.navigateBack() },
                                    onLockApp = onLockApp,
                                    onOpenPlans = { navState.openSubPage(AppDestination.PLANS) },
                                )

                                AppDestination.PAYMENTS -> PaymentsScreen(
                                    viewModel = paymentsViewModel,
                                    onNavigateBack = { navState.navigateBack() },
                                    onLockApp = onLockApp,
                                )

                                AppDestination.CREDITS -> CreditsScreen(
                                    viewModel = creditsViewModel,
                                    onNavigateBack = { navState.navigateBack() },
                                    onLockApp = onLockApp,
                                )

                                AppDestination.LICENSES -> LicensesScreen(
                                    viewModel = licensesViewModel,
                                    onNavigateBack = { navState.navigateBack() },
                                    onLockApp = onLockApp,
                                )

                                AppDestination.AUDIT -> AuditScreen(
                                    viewModel = auditViewModel,
                                    onNavigateBack = { navState.navigateBack() },
                                    onLockApp = onLockApp,
                                )

                                AppDestination.BACKUP -> BackupScreen(
                                    viewModel = backupViewModel,
                                    onNavigateBack = { navState.navigateBack() },
                                    onLockApp = onLockApp,
                                )

                                AppDestination.SECURITY_SETTINGS -> SecuritySettingsScreen(
                                    uiState = securityUiState,
                                    onNavigateBack = { navState.navigateBack() },
                                    onLockApp = onLockApp,
                                    onChangePin = securityViewModel::submitChangePin,
                                    onRequestGenerateNewKey = securityViewModel::requestGenerateNewKey,
                                    onRequestKeyAction = securityViewModel::requestKeyLifecycleAction,
                                    onRequestVerifyPosTrustedKey = securityViewModel::requestVerifyPosTrustedKey,
                                    onRequestClearPosTrustedKey = securityViewModel::requestClearPosTrustedKey,
                                    onRecheckPosTrustedKey = securityViewModel::refreshPosTrustedKeyVerification,
                                    onExportPublicKey = securityViewModel::exportPublicKey,
                                    onDismissExportedPublicKey = securityViewModel::dismissExportedPublicKey,
                                    onConfirmPendingKeyAction = securityViewModel::confirmPendingKeyAction,
                                    onDismissPendingKeyAction = securityViewModel::dismissPendingKeyAction,
                                    onKeyBackupDestinationPicked = securityViewModel::onKeyBackupDestinationPicked,
                                    onSubmitExportKeyBackup = securityViewModel::submitExportKeyBackup,
                                    onDismissKeyBackupDialog = securityViewModel::dismissKeyBackupDialog,
                                    onKeyRestoreSourcePicked = securityViewModel::onKeyRestoreSourcePicked,
                                    onValidateKeyRestore = securityViewModel::submitValidateKeyRestore,
                                    onToggleConfirmReplaceActiveKey = securityViewModel::toggleConfirmReplaceActiveKey,
                                    onConfirmKeyRestore = securityViewModel::submitConfirmKeyRestore,
                                    onDismissKeyRestoreDialog = securityViewModel::dismissKeyRestoreDialog,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
