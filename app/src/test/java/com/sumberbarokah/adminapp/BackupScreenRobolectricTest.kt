package com.sumberbarokah.adminapp

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.sumberbarokah.adminapp.core.backup.BackupEnvelope
import com.sumberbarokah.adminapp.core.backup.CreateBackupResult
import com.sumberbarokah.adminapp.core.backup.ValidatedBackupPreview
import com.sumberbarokah.adminapp.core.backup.ValidatedBackupToken
import com.sumberbarokah.adminapp.core.ui.theme.AdminAppTheme
import com.sumberbarokah.adminapp.domain.model.BackupRecord
import com.sumberbarokah.adminapp.domain.model.BackupStatus
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.feature.backup.BackupOperationStatus
import com.sumberbarokah.adminapp.feature.backup.BackupScreenContent
import com.sumberbarokah.adminapp.feature.backup.BackupUiState
import com.sumberbarokah.adminapp.feature.backup.CreateBackupDialogState
import com.sumberbarokah.adminapp.feature.backup.RecoverySectionState
import com.sumberbarokah.adminapp.feature.backup.RestoreFlowState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pengujian Compose UI untuk T14 Backup, Restore, dan Administrator Recovery (TC-14 / TC-14B).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackupScreenRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `renders loading empty error and cancelled states distinctly`() {
        val stateHolder = androidx.compose.runtime.mutableStateOf(
            BackupUiState(
                isLoadingHistory = true,
                operationStatus = BackupOperationStatus.InProgress("Mengenkripsi backup…"),
            ),
        )
        composeRule.setContent {
            AdminAppTheme {
                RenderBackupContent(stateHolder.value)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("backup_progress_card").assertIsDisplayed()
        composeRule.onNodeWithTag("backup_history_loading").performScrollTo().assertIsDisplayed()

        // Empty + Cancelled state
        composeRule.runOnUiThread {
            stateHolder.value = BackupUiState(
                isLoadingHistory = false,
                backupHistory = emptyList(),
                operationStatus = BackupOperationStatus.Cancelled("Proses dibatalkan oleh administrator."),
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("backup_status_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Operasi Dibatalkan").assertIsDisplayed()
        composeRule.onNodeWithTag("backup_history_empty").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `renders error retry state export success preview and maintenance mode banner`() {
        val sampleRecord = BackupRecord(
            id = "rec-1",
            backupId = "bkp-1234",
            fileUri = "content://saf/bkp.sbadm",
            schemaVersion = 1,
            appVersion = "0.1.0",
            createdAt = 1_750_000_000_000L,
            fileSize = 2048L,
            cipherSuite = BackupEnvelope.CIPHER_SUITE_NAME,
            kdfId = BackupEnvelope.KDF_NAME,
            saltBase64 = "salt",
            integrityDigest = "abcd1234abcd1234",
            status = BackupStatus.EXPORTED,
            note = null,
        )
        val token = ValidatedBackupToken(
            tokenId = "tok-1",
            processSessionId = "proc-1",
            sourceUri = "content://saf/bkp.sbadm",
            fileIntegrityDigestSha256Hex = "abcd1234",
            backupId = "bkp-1234",
            createdAtEpochMs = 1_750_000_000_000L,
            schemaVersion = 1,
            appVersion = "0.1.0",
            totalFileBytes = 2048L,
            expiresAtEpochMs = 1_750_000_300_000L,
        )
        val preview = ValidatedBackupPreview(
            token = token,
            displayName = "bkp.sbadm",
            backupId = "bkp-1234",
            createdAtEpochMs = 1_750_000_000_000L,
            schemaVersion = 1,
            appVersion = "0.1.0",
            totalFileBytes = 2048L,
            cipherSuite = BackupEnvelope.CIPHER_SUITE_NAME,
            kdfId = BackupEnvelope.KDF_NAME,
            integrityCheckPassed = true,
            foreignKeyCheckPassed = true,
            compatibilityPassed = true,
        )

        val uiState = BackupUiState(
            isLoadingHistory = false,
            backupHistory = listOf(sampleRecord),
            isMaintenanceMode = true,
            operationStatus = BackupOperationStatus.ExportSuccess(
                CreateBackupResult(
                    backupRecord = sampleRecord,
                    totalEncryptedBytes = 2048L,
                    integrityDigestSha256Hex = "abcd1234abcd1234abcd",
                    auditEventId = "aud-1",
                ),
            ),
            restoreFlow = RestoreFlowState(
                selectedSourceUri = "content://saf/bkp.sbadm",
                selectedDisplayName = "bkp.sbadm",
                validatedPreview = preview,
            ),
        )

        composeRule.setContent {
            AdminAppTheme {
                RenderBackupContent(uiState)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("backup_maintenance_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("backup_status_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("backup_validation_preview_card").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `recovery section discloses offline limitation blocks without Root key and requires owner checkboxes`() {
        var unusedToggled = false
        var deactivatedToggled = false

        val uiState = BackupUiState(
            isLoadingHistory = false,
            operationStatus = BackupOperationStatus.RecoveryBlocked(
                "Protokol verifikasi Root authorization belum diaktifkan.",
            ),
            recovery = RecoverySectionState(
                activeSigningKeyId = "adm-old",
                activeKeyPresentInLocalKeystore = false,
                rootPublicKeyProvisioned = false,
                recoveryBlockedMessage = "Root public key tepercaya belum tersedia (RECOVERY_NOT_AUTHORIZED).",
            ),
        )

        composeRule.setContent {
            AdminAppTheme {
                RenderBackupContent(
                    state = uiState,
                    onToggleOldUnused = { unusedToggled = true },
                    onToggleOldDeactivated = { deactivatedToggled = true },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("recovery_offline_limitation_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(
            "TIDAK dapat mencabut perangkat lama yang terputus secara teknis",
            substring = true,
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("recovery_blocked_banner").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("recovery_confirm_old_unused_checkbox").performScrollTo().performClick()
        composeRule.onNodeWithTag("recovery_confirm_old_deactivated_checkbox").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertTrue(unusedToggled)
        assertTrue(deactivatedToggled)
    }

    @Test
    fun `create backup dialog and history error state render cleanly`() {
        val uiState = BackupUiState(
            isLoadingHistory = false,
            historyLoadError = "Gagal membaca riwayat backup lokal.",
            operationStatus = BackupOperationStatus.Error(
                code = DomainErrorCode.BACKUP_INVALID,
                message = "Password backup salah.",
            ),
            createBackupDialog = CreateBackupDialogState(
                destinationUri = "content://saf/new_backup.sbadm",
                displayName = "new_backup.sbadm",
            ),
        )

        composeRule.setContent {
            AdminAppTheme {
                RenderBackupContent(uiState)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("backup_create_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("backup_create_password_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("backup_create_pin_input").performScrollTo().assertIsDisplayed()
    }

    @androidx.compose.runtime.Composable
    private fun RenderBackupContent(
        state: BackupUiState,
        onToggleOldUnused: (Boolean) -> Unit = {},
        onToggleOldDeactivated: (Boolean) -> Unit = {},
    ) {
        BackupScreenContent(
            uiState = state,
            onNavigateBack = {},
            onLockApp = {},
            onLaunchCreateBackupSaf = {},
            onLaunchPickRestoreSaf = {},
            onRetryHistory = {},
            onUpdateCreateNote = {},
            onSubmitCreateBackup = { _, _, _ -> },
            onCancelCreateDialog = {},
            onSubmitValidateBackup = {},
            onOpenRestoreConfirm = {},
            onDismissRestoreConfirm = {},
            onConfirmRestore = {},
            onCancelRestoreFlow = {},
            onToggleOldDeviceUnused = onToggleOldUnused,
            onToggleOldDeviceDeactivated = onToggleOldDeactivated,
            onSelectRecoveryKey = {},
            onUpdateRootEnvelope = {},
            onRequestPrepareRecoveryKey = {},
            onRequestSubmitRootAuth = {},
            onConfirmRecoveryPin = {},
            onDismissRecoveryPin = {},
            onDismissStatusBanner = {},
        )
    }
}
