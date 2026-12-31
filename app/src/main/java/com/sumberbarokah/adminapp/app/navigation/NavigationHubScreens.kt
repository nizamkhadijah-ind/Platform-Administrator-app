package com.sumberbarokah.adminapp.app.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Token
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.app.di.AppFoundationInfo
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfo
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfoContainer

private data class HubMenuItem(
    val titleResId: Int,
    val subtitleResId: Int,
    val icon: ImageVector,
    val testTag: String,
    val onClick: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MasterDataHubScreen(
    onOpenProducts: () -> Unit,
    onOpenTenants: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenPlans: () -> Unit,
    onLockApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = listOf(
        HubMenuItem(
            titleResId = R.string.nav_item_products_title,
            subtitleResId = R.string.nav_item_products_subtitle,
            icon = Icons.Outlined.Inventory2,
            testTag = "hub_item_products",
            onClick = onOpenProducts,
        ),
        HubMenuItem(
            titleResId = R.string.nav_item_tenants_title,
            subtitleResId = R.string.nav_item_tenants_subtitle,
            icon = Icons.Outlined.Business,
            testTag = "hub_item_tenants",
            onClick = onOpenTenants,
        ),
        HubMenuItem(
            titleResId = R.string.nav_item_devices_title,
            subtitleResId = R.string.nav_item_devices_subtitle,
            icon = Icons.Outlined.Devices,
            testTag = "hub_item_devices",
            onClick = onOpenDevices,
        ),
        HubMenuItem(
            titleResId = R.string.nav_item_plans_title,
            subtitleResId = R.string.nav_item_plans_subtitle,
            icon = Icons.Outlined.Layers,
            testTag = "hub_item_plans",
            onClick = onOpenPlans,
        ),
    )

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("master_data_hub_screen"),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            HubTopAppBar(
                title = stringResource(id = R.string.nav_tab_master_data),
                onLockApp = onLockApp,
                lockButtonTag = "master_data_lock_button",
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
                    .widthIn(max = 680.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.hub_master_data_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HubMenuGroupCard(items = items)
                Spacer(modifier = Modifier.size(4.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionsHubScreen(
    onOpenSubscriptions: () -> Unit,
    onOpenPayments: () -> Unit,
    onLockApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = listOf(
        HubMenuItem(
            titleResId = R.string.nav_item_subscriptions_title,
            subtitleResId = R.string.nav_item_subscriptions_subtitle,
            icon = Icons.Outlined.CreditCard,
            testTag = "hub_item_subscriptions",
            onClick = onOpenSubscriptions,
        ),
        HubMenuItem(
            titleResId = R.string.nav_item_payments_title,
            subtitleResId = R.string.nav_item_payments_subtitle,
            icon = Icons.AutoMirrored.Outlined.ReceiptLong,
            testTag = "hub_item_payments",
            onClick = onOpenPayments,
        ),
    )

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("subscriptions_hub_screen"),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            HubTopAppBar(
                title = stringResource(id = R.string.nav_tab_subscriptions),
                onLockApp = onLockApp,
                lockButtonTag = "subscriptions_hub_lock_button",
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
                    .widthIn(max = 680.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.hub_subscriptions_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HubMenuGroupCard(items = items)
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = AdminInfoContainer,
                    border = BorderStroke(1.dp, AdminInfo.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("subscriptions_hub_verification_notice"),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = AdminInfo,
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(18.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.hub_subscriptions_separation_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = AdminInfo,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreHubScreen(
    appInfo: AppFoundationInfo,
    expandedCategory: MoreCategory?,
    onToggleCategory: (MoreCategory) -> Unit,
    onOpenCredits: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenAudit: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    onLockApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val partnerItems = listOf(
        HubMenuItem(
            titleResId = R.string.nav_item_credits_title,
            subtitleResId = R.string.nav_item_credits_subtitle,
            icon = Icons.Outlined.Token,
            testTag = "hub_item_credits",
            onClick = onOpenCredits,
        ),
    )
    val securityItems = listOf(
        HubMenuItem(
            titleResId = R.string.nav_item_security_settings_title,
            subtitleResId = R.string.nav_item_security_settings_subtitle,
            icon = Icons.Outlined.Shield,
            testTag = "hub_item_security_settings",
            onClick = onOpenSecuritySettings,
        ),
        HubMenuItem(
            titleResId = R.string.nav_item_licenses_title,
            subtitleResId = R.string.nav_item_licenses_subtitle,
            icon = Icons.Outlined.VerifiedUser,
            testTag = "hub_item_licenses",
            onClick = onOpenLicenses,
        ),
        HubMenuItem(
            titleResId = R.string.nav_item_audit_title,
            subtitleResId = R.string.nav_item_audit_subtitle,
            icon = Icons.Outlined.History,
            testTag = "hub_item_audit",
            onClick = onOpenAudit,
        ),
        HubMenuItem(
            titleResId = R.string.nav_item_backup_title,
            subtitleResId = R.string.nav_item_backup_subtitle,
            icon = Icons.Outlined.Backup,
            testTag = "hub_item_backup",
            onClick = onOpenBackup,
        ),
    )

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("more_hub_screen"),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            HubTopAppBar(
                title = stringResource(id = R.string.nav_tab_more),
                onOpenSecuritySettings = onOpenSecuritySettings,
                onLockApp = onLockApp,
                lockButtonTag = "more_hub_lock_button",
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
                    .widthIn(max = 680.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.hub_more_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                ExpandableCategoryCard(
                    title = stringResource(id = R.string.more_category_partner_title),
                    subtitle = stringResource(id = R.string.more_category_partner_subtitle),
                    icon = Icons.Outlined.Storefront,
                    expanded = expandedCategory == MoreCategory.PARTNER_OPERATIONS,
                    headerTag = "more_category_partner_header",
                    onToggle = { onToggleCategory(MoreCategory.PARTNER_OPERATIONS) },
                    items = partnerItems,
                )

                ExpandableCategoryCard(
                    title = stringResource(id = R.string.more_category_security_title),
                    subtitle = stringResource(id = R.string.more_category_security_subtitle),
                    icon = Icons.Outlined.AdminPanelSettings,
                    expanded = expandedCategory == MoreCategory.SECURITY_MAINTENANCE,
                    headerTag = "more_category_security_header",
                    onToggle = { onToggleCategory(MoreCategory.SECURITY_MAINTENANCE) },
                    items = securityItems,
                )

                Spacer(modifier = Modifier.size(4.dp))

                CompactAppIdentityFooter(appInfo = appInfo)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HubTopAppBar(
    title: String,
    onLockApp: () -> Unit,
    lockButtonTag: String,
    onOpenSecuritySettings: (() -> Unit)? = null,
) {
    TopAppBar(
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
            IconButton(
                onClick = onLockApp,
                modifier = Modifier.testTag(lockButtonTag),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = stringResource(id = R.string.cd_lock_app_now),
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
        ),
    )
}

@Composable
private fun ExpandableCategoryCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    expanded: Boolean,
    headerTag: String,
    onToggle: () -> Unit,
    items: List<HubMenuItem>,
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "category_chevron_rotation",
    )

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (expanded) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clickable(role = Role.Button, onClick = onToggle)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag(headerTag),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (expanded) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (expanded) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier
                            .padding(8.dp)
                            .size(20.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) {
                        stringResource(id = R.string.cd_collapse_category, title)
                    } else {
                        stringResource(id = R.string.cd_expand_category, title)
                    },
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(22.dp)
                        .rotate(chevronRotation),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(180)),
                exit = shrinkVertically(animationSpec = tween(200)) + fadeOut(animationSpec = tween(140)),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    items.forEachIndexed { idx, item ->
                        if (idx > 0) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                                modifier = Modifier.padding(start = 68.dp),
                            )
                        }
                        HubMenuItemRow(item = item)
                    }
                }
            }
        }
    }
}

@Composable
private fun HubMenuGroupCard(
    items: List<HubMenuItem>,
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            items.forEachIndexed { idx, item ->
                if (idx > 0) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                        modifier = Modifier.padding(start = 68.dp),
                    )
                }
                HubMenuItemRow(item = item)
            }
        }
    }
}

@Composable
private fun HubMenuItemRow(
    item: HubMenuItem,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = item.onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(item.testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(8.dp)
                    .size(20.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(id = item.titleResId),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(id = item.subtitleResId),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun CompactAppIdentityFooter(
    appInfo: AppFoundationInfo,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("more_app_identity_footer"),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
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
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(id = R.string.app_full_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${appInfo.applicationId} • v${appInfo.versionName} (${appInfo.versionCode})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(id = R.string.foundation_badge_offline),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
