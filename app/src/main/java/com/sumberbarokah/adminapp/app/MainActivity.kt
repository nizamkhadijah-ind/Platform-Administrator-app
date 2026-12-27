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
import com.sumberbarokah.adminapp.feature.products.ProductsScreen
import com.sumberbarokah.adminapp.feature.products.ProductsViewModel
import com.sumberbarokah.adminapp.feature.security.SecurityGateHost
import com.sumberbarokah.adminapp.feature.security.SecurityViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var appFoundationInfo: AppFoundationInfo

    private val securityViewModel: SecurityViewModel by viewModels()
    private val productsViewModel: ProductsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AdminAppTheme {
                var showProducts by rememberSaveable { mutableStateOf(false) }

                SecurityGateHost(
                    viewModel = securityViewModel,
                ) { onOpenSecuritySettings, onLockApp ->
                    if (showProducts) {
                        ProductsScreen(
                            viewModel = productsViewModel,
                            onNavigateBack = { showProducts = false },
                            onLockApp = onLockApp,
                        )
                    } else {
                        FoundationRootScreen(
                            appInfo = appFoundationInfo,
                            onOpenSecuritySettings = onOpenSecuritySettings,
                            onLockApp = onLockApp,
                            onOpenProducts = { showProducts = true },
                        )
                    }
                }
            }
        }
    }
}
