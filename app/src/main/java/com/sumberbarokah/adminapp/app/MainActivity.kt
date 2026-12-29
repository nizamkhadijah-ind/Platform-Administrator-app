package com.sumberbarokah.adminapp.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.sumberbarokah.adminapp.app.di.AppFoundationInfo
import com.sumberbarokah.adminapp.core.ui.FoundationRootScreen
import com.sumberbarokah.adminapp.core.ui.theme.AdminAppTheme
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
import com.sumberbarokah.adminapp.feature.security.SecurityViewModel
import com.sumberbarokah.adminapp.feature.subscriptions.SubscriptionsScreen
import com.sumberbarokah.adminapp.feature.subscriptions.SubscriptionsViewModel
import com.sumberbarokah.adminapp.feature.tenants.TenantsScreen
import com.sumberbarokah.adminapp.feature.tenants.TenantsViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

private enum class FoundationDestination {
    ROOT,
    PRODUCTS,
    TENANTS,
    DEVICES,
    PLANS,
    SUBSCRIPTIONS,
    PAYMENTS,
    CREDITS,
    QR_SCANNER,
    DASHBOARD,
    LICENSES,
    AUDIT,
    BACKUP,
}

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
                var destination by rememberSaveable { mutableStateOf(FoundationDestination.ROOT) }

                SecurityGateHost(
                    viewModel = securityViewModel,
                ) { onOpenSecuritySettings, onLockApp ->
                    when (destination) {
                        FoundationDestination.PRODUCTS -> ProductsScreen(
                            viewModel = productsViewModel,
                            onNavigateBack = { destination = FoundationDestination.ROOT },
                            onLockApp = onLockApp,
                        )
                        FoundationDestination.TENANTS -> TenantsScreen(
                            viewModel = tenantsViewModel,
                            onNavigateBack = { destination = FoundationDestination.ROOT },
                            onLockApp = onLockApp,
                        )
                        FoundationDestination.DEVICES -> DevicesScreen(
                            viewModel = devicesViewModel,
                            onNavigateBack = { destination = FoundationDestination.ROOT },
                            onLockApp = onLockApp,
                        )
                        FoundationDestination.PLANS -> PlansScreen(
                            viewModel = plansViewModel,
                            onNavigateBack = { destination = FoundationDestination.ROOT },
                            onLockApp = onLockApp,
                            onOpenSubscriptions = { destination = FoundationDestination.SUBSCRIPTIONS },
                        )
                        FoundationDestination.SUBSCRIPTIONS -> SubscriptionsScreen(
                            viewModel = subscriptionsViewModel,
                            onNavigateBack = { destination = FoundationDestination.ROOT },
                            onLockApp = onLockApp,
                            onOpenPlans = { destination = FoundationDestination.PLANS },
                        )
                        FoundationDestination.PAYMENTS -> PaymentsScreen(
                            viewModel = paymentsViewModel,
                            onNavigateBack = { destination = FoundationDestination.ROOT },
                            onLockApp = onLockApp,
                        )
                        FoundationDestination.CREDITS -> CreditsScreen(
                            viewModel = creditsViewModel,
                            onNavigateBack = { destination = FoundationDestination.ROOT },
                            onLockApp = onLockApp,
                        )
                        FoundationDestination.QR_SCANNER -> QrScannerScreen(
                            viewModel = qrScannerViewModel,
                            onNavigateBack = { destination = FoundationDestination.ROOT },
                            onLockApp = onLockApp,
                        )
                        FoundationDestination.DASHBOARD -> DashboardScreen(
                            viewModel = dashboardViewModel,
                            onNavigateBack = { destination = FoundationDestination.ROOT },
                            onLockApp = onLockApp,
                            onOpenLicenses = { destination = FoundationDestination.LICENSES },
                            onOpenAudit = { destination = FoundationDestination.AUDIT },
                            onOpenProducts = { destination = FoundationDestination.PRODUCTS },
                            onOpenTenants = { destination = FoundationDestination.TENANTS },
                            onOpenDevices = { destination = FoundationDestination.DEVICES },
                            onOpenSubscriptions = { destination = FoundationDestination.SUBSCRIPTIONS },
                            onOpenPayments = { destination = FoundationDestination.PAYMENTS },
                            onOpenCredits = { destination = FoundationDestination.CREDITS },
                            onOpenQrScanner = { destination = FoundationDestination.QR_SCANNER },
                        )
                        FoundationDestination.LICENSES -> LicensesScreen(
                            viewModel = licensesViewModel,
                            onNavigateBack = { destination = FoundationDestination.ROOT },
                            onLockApp = onLockApp,
                        )
                        FoundationDestination.AUDIT -> AuditScreen(
                            viewModel = auditViewModel,
                            onNavigateBack = { destination = FoundationDestination.ROOT },
                            onLockApp = onLockApp,
                        )
                        FoundationDestination.BACKUP -> BackupScreen(
                            viewModel = backupViewModel,
                            onNavigateBack = { destination = FoundationDestination.ROOT },
                            onLockApp = onLockApp,
                        )
                        FoundationDestination.ROOT -> FoundationRootScreen(
                            appInfo = appFoundationInfo,
                            onOpenSecuritySettings = onOpenSecuritySettings,
                            onLockApp = onLockApp,
                            onOpenProducts = { destination = FoundationDestination.PRODUCTS },
                            onOpenTenants = { destination = FoundationDestination.TENANTS },
                            onOpenDevices = { destination = FoundationDestination.DEVICES },
                            onOpenPlans = { destination = FoundationDestination.PLANS },
                            onOpenSubscriptions = { destination = FoundationDestination.SUBSCRIPTIONS },
                            onOpenPayments = { destination = FoundationDestination.PAYMENTS },
                            onOpenCredits = { destination = FoundationDestination.CREDITS },
                            onOpenQrScanner = { destination = FoundationDestination.QR_SCANNER },
                            onOpenDashboard = { destination = FoundationDestination.DASHBOARD },
                            onOpenLicenses = { destination = FoundationDestination.LICENSES },
                            onOpenAudit = { destination = FoundationDestination.AUDIT },
                            onOpenBackup = { destination = FoundationDestination.BACKUP },
                        )
                    }
                }
            }
        }
    }
}
