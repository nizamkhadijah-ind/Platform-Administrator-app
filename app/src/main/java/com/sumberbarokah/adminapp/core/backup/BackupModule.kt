package com.sumberbarokah.adminapp.core.backup

import android.content.Context
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import com.sumberbarokah.adminapp.domain.repository.BackupRepository
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.usecase.backup.CreateBackupUseCase
import com.sumberbarokah.adminapp.domain.usecase.backup.GetRecoveryReadinessUseCase
import com.sumberbarokah.adminapp.domain.usecase.backup.ObserveBackupHistoryUseCase
import com.sumberbarokah.adminapp.domain.usecase.backup.PrepareReplacementKeyPairUseCase
import com.sumberbarokah.adminapp.domain.usecase.backup.RestoreBackupUseCase
import com.sumberbarokah.adminapp.domain.usecase.backup.SubmitRootRecoveryAuthorizationUseCase
import com.sumberbarokah.adminapp.domain.usecase.backup.ValidateBackupUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.VerifyRootAuthorizationUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object BackupModule {

    @Provides
    @Singleton
    fun provideBackupCrypto(): BackupCrypto = BackupCrypto()

    @Provides
    @Singleton
    fun provideBackupStorageGateway(
        @ApplicationContext context: Context,
    ): BackupStorageGateway = SafBackupStorageGateway(context)

    @Provides
    fun provideObserveBackupHistoryUseCase(
        backupRepository: BackupRepository,
    ): ObserveBackupHistoryUseCase = ObserveBackupHistoryUseCase(backupRepository)

    @Provides
    fun provideCreateBackupUseCase(
        backupManager: BackupManager,
    ): CreateBackupUseCase = CreateBackupUseCase(backupManager)

    @Provides
    fun provideValidateBackupUseCase(
        backupManager: BackupManager,
    ): ValidateBackupUseCase = ValidateBackupUseCase(backupManager)

    @Provides
    fun provideRestoreBackupUseCase(
        backupManager: BackupManager,
    ): RestoreBackupUseCase = RestoreBackupUseCase(backupManager)

    @Provides
    fun provideGetRecoveryReadinessUseCase(
        adminSecurityStateRepository: AdminSecurityStateRepository,
        signingKeyRepository: SigningKeyRepository,
        signingService: SigningService,
    ): GetRecoveryReadinessUseCase = GetRecoveryReadinessUseCase(
        adminSecurityStateRepository = adminSecurityStateRepository,
        signingKeyRepository = signingKeyRepository,
        signingService = signingService,
    )

    @Provides
    fun providePrepareReplacementKeyPairUseCase(
        signingKeyRepository: SigningKeyRepository,
        signingService: SigningService,
        auditService: AuditService,
    ): PrepareReplacementKeyPairUseCase = PrepareReplacementKeyPairUseCase(
        signingKeyRepository = signingKeyRepository,
        signingService = signingService,
        auditService = auditService,
    )

    @Provides
    fun provideSubmitRootRecoveryAuthorizationUseCase(
        signingKeyRepository: SigningKeyRepository,
        signingService: SigningService,
        verifyRootAuthorizationUseCase: VerifyRootAuthorizationUseCase,
        auditService: AuditService,
    ): SubmitRootRecoveryAuthorizationUseCase = SubmitRootRecoveryAuthorizationUseCase(
        signingKeyRepository = signingKeyRepository,
        signingService = signingService,
        verifyRootAuthorizationUseCase = verifyRootAuthorizationUseCase,
        auditService = auditService,
    )
}
