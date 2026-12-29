package com.sumberbarokah.adminapp.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Token
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.app.di.AppFoundationInfo
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccess
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccessContainer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoundationRootScreen(
    appInfo: AppFoundationInfo,
    modifier: Modifier = Modifier,
    onOpenSecuritySettings: (() -> Unit)? = null,
    onLockApp: (() -> Unit)? = null,
    onOpenProducts: (() -> Unit)? = null,
    onOpenTenants: (() -> Unit)? = null,
    onOpenDevices: (() -> Unit)? = null,
    onOpenPlans: (() -> Unit)? = null,
    onOpenSubscriptions: (() -> Unit)? = null,
    onOpenPayments: (() -> Unit)? = null,
    onOpenCredits: (() -> Unit)? = null,
    onOpenQrScanner: (() -> Unit)? = null,
    onOpenDashboard: (() -> Unit)? = null,
    onOpenLicenses: (() -> Unit)? = null,
    onOpenAudit: (() -> Unit)? = null,
    onOpenBackup: (() -> Unit)? = null,
) {
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("foundation_root_scaffold"),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_admin_emblem),
                            contentDescription = stringResource(id = R.string.cd_admin_emblem),
                            modifier = Modifier
                                .size(32.dp)
                                .clip(MaterialTheme.shapes.small),
                        )
                        Text(
                            text = stringResource(id = R.string.app_full_title),
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.testTag("foundation_top_title"),
                        )
                    }
                },
                actions = {
                    if (onOpenSecuritySettings != null) {
                        IconButton(
                            onClick = onOpenSecuritySettings,
                            modifier = Modifier.testTag("open_security_settings_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = stringResource(id = R.string.cd_open_security_settings),
                            )
                        }
                    }
                    if (onLockApp != null) {
                        IconButton(
                            onClick = onLockApp,
                            modifier = Modifier.testTag("top_bar_lock_app_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = stringResource(id = R.string.cd_lock_app_now),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.testTag("offline_status_badge"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = stringResource(id = R.string.cd_offline_status_icon),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.foundation_badge_offline),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }

                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("foundation_status_card"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = AdminSuccessContainer,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = stringResource(id = R.string.cd_verified_icon),
                                    tint = AdminSuccess,
                                    modifier = Modifier
                                        .padding(6.dp)
                                        .size(20.dp),
                                )
                            }
                            Column {
                                Text(
                                    text = stringResource(id = R.string.foundation_card_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.testTag("foundation_card_title"),
                                )
                                Text(
                                    text = stringResource(id = R.string.foundation_card_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                        FoundationMetadataRow(
                            label = stringResource(id = R.string.foundation_identity_label),
                            value = appInfo.applicationId,
                            valueTag = "foundation_application_id",
                        )
                        FoundationMetadataRow(
                            label = stringResource(id = R.string.foundation_version_label),
                            value = "${appInfo.versionName} (${appInfo.versionCode})",
                            valueTag = "foundation_version_value",
                        )
                        FoundationMetadataRow(
                            label = stringResource(id = R.string.foundation_runtime_label),
                            value = stringResource(id = R.string.foundation_runtime_value),
                            valueTag = "foundation_runtime_value",
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(id = R.string.foundation_note),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                }

                if (onOpenProducts != null) {
                    Button(
                        onClick = onOpenProducts,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_products_registry_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Inventory2,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.products_entry_button),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }

                if (onOpenTenants != null) {
                    OutlinedButton(
                        onClick = onOpenTenants,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_tenants_registry_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Business,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.tenants_entry_button),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }

                if (onOpenDevices != null) {
                    OutlinedButton(
                        onClick = onOpenDevices,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_devices_registry_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Devices,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.devices_entry_button),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }

                if (onOpenPlans != null) {
                    OutlinedButton(
                        onClick = onOpenPlans,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_plans_registry_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Layers,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.plans_entry_button),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }

                if (onOpenSubscriptions != null) {
                    OutlinedButton(
                        onClick = onOpenSubscriptions,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_subscriptions_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CreditCard,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.subscriptions_entry_button),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }

                if (onOpenPayments != null) {
                    OutlinedButton(
                        onClick = onOpenPayments,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_payments_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ReceiptLong,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.payments_entry_button),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }

                if (onOpenCredits != null) {
                    OutlinedButton(
                        onClick = onOpenCredits,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_credits_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Token,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.credits_entry_button),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }

                if (onOpenQrScanner != null) {
                    OutlinedButton(
                        onClick = onOpenQrScanner,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_qr_scanner_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.QrCodeScanner,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.qr_scanner_entry_button),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }

                if (onOpenDashboard != null) {
                    OutlinedButton(
                        onClick = onOpenDashboard,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_dashboard_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Dashboard,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.dashboard_entry_button),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }

                if (onOpenLicenses != null) {
                    OutlinedButton(
                        onClick = onOpenLicenses,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_licenses_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.VerifiedUser,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.licenses_entry_button),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }

                if (onOpenAudit != null) {
                    OutlinedButton(
                        onClick = onOpenAudit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_audit_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.History,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.audit_entry_button),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }

                if (onOpenBackup != null) {
                    OutlinedButton(
                        onClick = onOpenBackup,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_backup_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Backup,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.backup_entry_button),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FoundationMetadataRow(
    label: String,
    value: String,
    valueTag: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag(valueTag),
        )
    }
}
