package com.sumberbarokah.adminapp.core.security

import com.sumberbarokah.adminapp.BuildConfig
import com.sumberbarokah.adminapp.core.backup.BackupCrypto
import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.security.BootstrapAdministratorUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ChangeAdministratorPinUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ClearPosTrustedKeyAttestationUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ExportSigningKeyBackupUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ExportSigningPublicKeyUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.GenerateSigningKeyUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.GetAdministratorSetupStateUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ManageSigningKeyLifecycleUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ObserveSigningKeysUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.PinSecurityPolicy
import com.sumberbarokah.adminapp.domain.usecase.security.RecordPosTrustedKeyAttestationUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.RestoreSigningKeyUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.UnlockAdministratorUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ValidateSigningKeyBackupUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.VerifyReauthenticationUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.VerifyRootAuthorizationUseCase
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Binding Hilt untuk komponen keamanan T04.
 * Hanya mengikat `AndroidKeystoreSigningService` dan `PendingContractRootAuthorizationVerifier`
 * pada source main — tidak ada debug/fake signing key.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class SecurityModule {

    @Binds
    @Singleton
    abstract fun bindSigningService(impl: AndroidKeystoreSigningService): SigningService

    @Binds
    @Singleton
    abstract fun bindRootAuthorizationVerifier(
        impl: PendingContractRootAuthorizationVerifier,
    ): RootAuthorizationVerifier

    @Binds
    @Singleton
    abstract fun bindPosTrustedKeyAttestationStore(
        impl: SharedPreferencesPosTrustedKeyAttestationStore,
    ): PosTrustedKeyAttestationStore

    @Binds
    @Singleton
    abstract fun bindPosTrustedKeyProvisioningGate(
        impl: VerifiedPosTrustedKeyProvisioningGate,
    ): PosTrustedKeyProvisioningGate

    @Binds
    @Singleton
    abstract fun bindCatalogKeyProvider(
        impl: AssetEmbeddedCatalogKeyProvider,
    ): CatalogKeyProvider

    @Binds
    @Singleton
    abstract fun bindLocalKeyWrappingCipher(
        impl: AndroidKeystoreKeyWrappingCipher,
    ): LocalKeyWrappingCipher

    companion object {
        @Provides
        @Singleton
        fun providePinSecurityPolicy(): PinSecurityPolicy = PinSecurityPolicy()

        @Provides
        fun provideGetAdministratorSetupStateUseCase(
            securityStateRepository: AdminSecurityStateRepository,
            signingKeyRepository: SigningKeyRepository,
        ): GetAdministratorSetupStateUseCase = GetAdministratorSetupStateUseCase(
            securityStateRepository = securityStateRepository,
            signingKeyRepository = signingKeyRepository,
        )

        @Provides
        fun provideObserveSigningKeysUseCase(
            signingKeyRepository: SigningKeyRepository,
        ): ObserveSigningKeysUseCase = ObserveSigningKeysUseCase(signingKeyRepository)

        @Provides
        fun provideBootstrapAdministratorUseCase(
            securityStateRepository: AdminSecurityStateRepository,
            signingKeyRepository: SigningKeyRepository,
            signingService: SigningService,
            auditService: AuditService,
            pinSecurityPolicy: PinSecurityPolicy,
        ): BootstrapAdministratorUseCase = BootstrapAdministratorUseCase(
            securityStateRepository = securityStateRepository,
            signingKeyRepository = signingKeyRepository,
            signingService = signingService,
            auditService = auditService,
            pinSecurityPolicy = pinSecurityPolicy,
        )

        @Provides
        fun provideUnlockAdministratorUseCase(
            securityStateRepository: AdminSecurityStateRepository,
            auditService: AuditService,
            transactionRunner: TransactionRunner,
            pinSecurityPolicy: PinSecurityPolicy,
        ): UnlockAdministratorUseCase = UnlockAdministratorUseCase(
            securityStateRepository = securityStateRepository,
            auditService = auditService,
            transactionRunner = transactionRunner,
            pinSecurityPolicy = pinSecurityPolicy,
        )

        @Provides
        fun provideVerifyReauthenticationUseCase(
            unlockAdministratorUseCase: UnlockAdministratorUseCase,
            pinSecurityPolicy: PinSecurityPolicy,
        ): VerifyReauthenticationUseCase = VerifyReauthenticationUseCase(
            unlockAdministratorUseCase = unlockAdministratorUseCase,
            pinSecurityPolicy = pinSecurityPolicy,
        )

        @Provides
        fun provideChangeAdministratorPinUseCase(
            securityStateRepository: AdminSecurityStateRepository,
            unlockAdministratorUseCase: UnlockAdministratorUseCase,
            auditService: AuditService,
            pinSecurityPolicy: PinSecurityPolicy,
        ): ChangeAdministratorPinUseCase = ChangeAdministratorPinUseCase(
            securityStateRepository = securityStateRepository,
            unlockAdministratorUseCase = unlockAdministratorUseCase,
            auditService = auditService,
            pinSecurityPolicy = pinSecurityPolicy,
        )

        @Provides
        fun provideGenerateSigningKeyUseCase(
            signingKeyRepository: SigningKeyRepository,
            signingService: SigningService,
            auditService: AuditService,
        ): GenerateSigningKeyUseCase = GenerateSigningKeyUseCase(
            signingKeyRepository = signingKeyRepository,
            signingService = signingService,
            auditService = auditService,
        )

        @Provides
        fun provideManageSigningKeyLifecycleUseCase(
            signingKeyRepository: SigningKeyRepository,
            securityStateRepository: AdminSecurityStateRepository,
            signingService: SigningService,
            auditService: AuditService,
        ): ManageSigningKeyLifecycleUseCase = ManageSigningKeyLifecycleUseCase(
            signingKeyRepository = signingKeyRepository,
            securityStateRepository = securityStateRepository,
            signingService = signingService,
            auditService = auditService,
        )

        @Provides
        fun provideExportSigningPublicKeyUseCase(
            signingKeyRepository: SigningKeyRepository,
            signingService: SigningService,
            auditService: AuditService,
        ): ExportSigningPublicKeyUseCase = ExportSigningPublicKeyUseCase(
            signingKeyRepository = signingKeyRepository,
            signingService = signingService,
            auditService = auditService,
        )

        @Provides
        fun provideVerifyRootAuthorizationUseCase(
            signingService: SigningService,
            auditService: AuditService,
        ): VerifyRootAuthorizationUseCase = VerifyRootAuthorizationUseCase(
            signingService = signingService,
            auditService = auditService,
        )

        @Provides
        fun provideRecordPosTrustedKeyAttestationUseCase(
            signingKeyRepository: SigningKeyRepository,
            signingService: SigningService,
            attestationStore: PosTrustedKeyAttestationStore,
            auditService: AuditService,
        ): RecordPosTrustedKeyAttestationUseCase = RecordPosTrustedKeyAttestationUseCase(
            signingKeyRepository = signingKeyRepository,
            signingService = signingService,
            attestationStore = attestationStore,
            auditService = auditService,
        )

        @Provides
        fun provideClearPosTrustedKeyAttestationUseCase(
            attestationStore: PosTrustedKeyAttestationStore,
            auditService: AuditService,
        ): ClearPosTrustedKeyAttestationUseCase = ClearPosTrustedKeyAttestationUseCase(
            attestationStore = attestationStore,
            auditService = auditService,
        )

        @Provides
        @Singleton
        fun provideSigningKeyBackupCrypto(
            backupCrypto: BackupCrypto,
        ): SigningKeyBackupCrypto = SigningKeyBackupCrypto(backupCrypto = backupCrypto)

        @Provides
        fun provideExportSigningKeyBackupUseCase(
            signingKeyRepository: SigningKeyRepository,
            recoverableKeyStore: RecoverableSigningKeyStore,
            backupCrypto: BackupCrypto,
            keyBackupCrypto: SigningKeyBackupCrypto,
            auditService: AuditService,
        ): ExportSigningKeyBackupUseCase = ExportSigningKeyBackupUseCase(
            signingKeyRepository = signingKeyRepository,
            recoverableKeyStore = recoverableKeyStore,
            backupCrypto = backupCrypto,
            keyBackupCrypto = keyBackupCrypto,
            auditService = auditService,
            appVersion = BuildConfig.VERSION_NAME,
        )

        @Provides
        fun provideValidateSigningKeyBackupUseCase(
            signingKeyRepository: SigningKeyRepository,
            keyBackupCrypto: SigningKeyBackupCrypto,
        ): ValidateSigningKeyBackupUseCase = ValidateSigningKeyBackupUseCase(
            signingKeyRepository = signingKeyRepository,
            keyBackupCrypto = keyBackupCrypto,
        )

        @Provides
        fun provideRestoreSigningKeyUseCase(
            signingKeyRepository: SigningKeyRepository,
            securityStateRepository: AdminSecurityStateRepository,
            recoverableKeyStore: RecoverableSigningKeyStore,
            keyBackupCrypto: SigningKeyBackupCrypto,
            auditService: AuditService,
        ): RestoreSigningKeyUseCase = RestoreSigningKeyUseCase(
            signingKeyRepository = signingKeyRepository,
            securityStateRepository = securityStateRepository,
            recoverableKeyStore = recoverableKeyStore,
            keyBackupCrypto = keyBackupCrypto,
            auditService = auditService,
        )
    }
}
