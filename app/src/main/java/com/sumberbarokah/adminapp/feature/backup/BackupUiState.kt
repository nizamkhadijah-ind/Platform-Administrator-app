package com.sumberbarokah.adminapp.feature.backup

import com.sumberbarokah.adminapp.core.backup.CreateBackupResult
import com.sumberbarokah.adminapp.core.backup.RestoreBackupResult
import com.sumberbarokah.adminapp.core.backup.ValidatedBackupPreview
import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.BackupRecord
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.SigningKey

sealed interface BackupOperationStatus {
    data object Idle : BackupOperationStatus
    data class InProgress(val phaseLabel: String) : BackupOperationStatus
    data class ExportSuccess(val result: CreateBackupResult) : BackupOperationStatus
    data class RestoreSuccess(val result: RestoreBackupResult) : BackupOperationStatus
    data class Error(
        val code: DomainErrorCode? = null,
        val message: String,
    ) : BackupOperationStatus
    data class Cancelled(val message: String) : BackupOperationStatus
    data class RecoveryBlocked(val message: String) : BackupOperationStatus
}

data class CreateBackupDialogState(
    val destinationUri: String,
    val displayName: String?,
    val note: String = "",
    val errorMessage: String? = null,
    val errorField: String? = null,
)

data class RestoreFlowState(
    val selectedSourceUri: String? = null,
    val selectedDisplayName: String? = null,
    val validatedPreview: ValidatedBackupPreview? = null,
    val showRestoreConfirmDialog: Boolean = false,
    val validationError: String? = null,
    val restoreDialogError: String? = null,
)

enum class RecoveryPinAction {
    PREPARE_KEYPAIR,
    SUBMIT_ROOT_AUTHORIZATION,
}

data class RecoverySectionState(
    val isLoading: Boolean = false,
    val deviceStatus: AdministratorDeviceStatus? = null,
    val activeSigningKeyId: String? = null,
    val activeSigningKeyFingerprint: String? = null,
    val activeKeyPresentInLocalKeystore: Boolean = false,
    val pendingRecoveryKeys: List<SigningKey> = emptyList(),
    val rootPublicKeyProvisioned: Boolean = false,
    val oldDeviceNoLongerUsedConfirmed: Boolean = false,
    val oldDeviceOperationallyDeactivatedConfirmed: Boolean = false,
    val selectedRecoveryKeyId: String? = null,
    val rootEnvelopeInput: String = "",
    val pendingPinAction: RecoveryPinAction? = null,
    val recoveryPinDialogError: String? = null,
    val recoveryFeedbackMessage: String? = null,
    val recoveryBlockedMessage: String? = null,
)

data class BackupUiState(
    val isLoadingHistory: Boolean = true,
    val historyLoadError: String? = null,
    val backupHistory: List<BackupRecord> = emptyList(),
    val isMaintenanceMode: Boolean = false,
    val operationStatus: BackupOperationStatus = BackupOperationStatus.Idle,
    val createBackupDialog: CreateBackupDialogState? = null,
    val restoreFlow: RestoreFlowState = RestoreFlowState(),
    val recovery: RecoverySectionState = RecoverySectionState(),
) {
    val latestBackup: BackupRecord?
        get() = backupHistory.firstOrNull()

    val isBusy: Boolean
        get() = operationStatus is BackupOperationStatus.InProgress || isMaintenanceMode
}
