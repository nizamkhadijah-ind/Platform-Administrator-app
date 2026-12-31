package com.sumberbarokah.adminapp

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import com.sumberbarokah.adminapp.app.di.AppFoundationInfo
import com.sumberbarokah.adminapp.app.navigation.AppDestination
import com.sumberbarokah.adminapp.app.navigation.MainNavigationState
import com.sumberbarokah.adminapp.app.navigation.MainTab
import com.sumberbarokah.adminapp.app.navigation.MoreCategory
import com.sumberbarokah.adminapp.app.navigation.MoreHubScreen
import com.sumberbarokah.adminapp.core.qr.PosQrSignatureVerifier
import com.sumberbarokah.adminapp.core.security.AdminSessionState
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyAttestation
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningContract
import com.sumberbarokah.adminapp.core.security.SharedPreferencesPosTrustedKeyAttestationStore
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.core.security.VerifiedPosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.core.ui.theme.AdminAppTheme
import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.KeyCreationResult
import com.sumberbarokah.adminapp.domain.model.PublicKeyExport
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationEnvelope
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationVerification
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyRole
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.model.SigningPayloadResult
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.service.AuditedTransactionResult
import com.sumberbarokah.adminapp.domain.usecase.security.ClearPosTrustedKeyAttestationUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.RecordPosTrustedKeyAttestationUseCase
import com.sumberbarokah.adminapp.feature.security.PendingKeyAction
import com.sumberbarokah.adminapp.feature.security.SecuritySettingsScreen
import com.sumberbarokah.adminapp.feature.security.SecurityUiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SecurityNavigationAndProvisioningRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val appInfo = AppFoundationInfo(
        applicationId = "com.sumberbarokah.adminapp",
        versionName = "0.1.0",
        versionCode = 1,
    )

    private val nowMs = 1_735_000_200_000L

    @Test
    fun `navigation state routes security settings under more supports back renavigation and saver`() {
        assertEquals(
            listOf(
                MainTab.DASHBOARD,
                MainTab.ACTIVATION,
                MainTab.MASTER_DATA,
                MainTab.SUBSCRIPTIONS,
                MainTab.MORE,
            ),
            MainTab.entries,
        )

        val state = MainNavigationState()
        state.selectTab(MainTab.MORE)
        state.toggleMoreCategory(MoreCategory.SECURITY_MAINTENANCE)
        state.openSubPage(AppDestination.SECURITY_SETTINGS)

        assertEquals(AppDestination.SECURITY_SETTINGS, state.currentDestination)
        assertEquals(MainTab.MORE, state.activeParentTab)
        assertFalse(state.isTopLevelVisible)
        assertTrue(state.canNavigateBack)

        val saved = with(MainNavigationState.Saver) {
            val scope = androidx.compose.runtime.saveable.SaverScope { true }
            scope.save(state)
        }
        val restored = MainNavigationState.Saver.restore(saved!!)!!
        assertEquals(AppDestination.SECURITY_SETTINGS, restored.currentDestination)
        assertEquals(MainTab.MORE, restored.activeTab)
        assertEquals(MainTab.MORE, restored.activeParentTab)
        assertEquals(MoreCategory.SECURITY_MAINTENANCE, restored.expandedMoreCategory)

        assertTrue(restored.navigateBack())
        assertEquals(AppDestination.MORE, restored.currentDestination)
        assertTrue(restored.isTopLevelVisible)

        restored.openSubPage(AppDestination.SECURITY_SETTINGS)
        assertEquals(AppDestination.SECURITY_SETTINGS, restored.currentDestination)
    }

    @Test
    fun `more hub exposes pengaturan keamanan in security category and triggers navigation`() {
        var openSecurityCount = 0
        composeRule.setContent {
            AdminAppTheme {
                val navState = androidx.compose.runtime.remember {
                    MainNavigationState(
                        initialTabHistory = listOf(MainTab.DASHBOARD, MainTab.MORE),
                    )
                }
                MoreHubScreen(
                    appInfo = appInfo,
                    expandedCategory = navState.expandedMoreCategory,
                    onToggleCategory = navState::toggleMoreCategory,
                    onOpenCredits = {},
                    onOpenLicenses = {},
                    onOpenAudit = {},
                    onOpenBackup = {},
                    onOpenSecuritySettings = { openSecurityCount++ },
                    onLockApp = {},
                )
            }
        }

        composeRule.onNodeWithTag("hub_item_security_settings").assertDoesNotExist()
        composeRule.onNodeWithTag("more_category_security_header").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hub_item_security_settings")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, openSecurityCount)

        composeRule.onNodeWithTag("open_security_settings_button").performClick()
        assertEquals(2, openSecurityCount)
    }

    @Test
    fun `security settings only displays verified badge when live ecdsa self test passes`() {
        val kp = generateEcP256KeyPair()
        val fp = PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_FINGERPRINT_SHA256
        val keyId = PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_KEY_ID
        val attestation = PosTrustedKeyAttestation(
            keyId = keyId,
            algorithm = PosTrustedKeyProvisioningContract.REQUIRED_ALGORITHM,
            keyFormat = PosTrustedKeyProvisioningContract.REQUIRED_KEY_FORMAT,
            publicKeySpkiB64 = Base64.getEncoder().encodeToString(kp.public.encoded),
            fingerprintSha256 = fp,
            verifiedAtEpochMs = nowMs,
        )
        val activeKey = SigningKey(
            id = "sk-1",
            keyId = keyId,
            keyRole = SigningKeyRole.ADMIN_SIGNING,
            algorithm = PosTrustedKeyProvisioningContract.REQUIRED_ALGORITHM,
            publicKeyPem = null,
            publicKeyFingerprint = fp,
            keystoreAlias = "admin_signing_$keyId",
            status = SigningKeyStatus.ACTIVE,
            validFrom = nowMs,
            validUntil = null,
            rootCertificate = null,
            createdAt = nowMs,
            updatedAt = nowMs,
        )

        val liveFailureMsg = "Self-test signature ECDSA P-256 gagal diverifikasi."
        var uiState by mutableStateOf(
            SecurityUiState(
                sessionState = AdminSessionState.Unlocked(unlockedAtEpochMs = nowMs),
                activeSigningKeyId = keyId,
                deviceStatus = AdministratorDeviceStatus.ACTIVE,
                signingKeys = listOf(activeKey),
                posTrustedKeyAttestation = attestation,
                posTrustedKeyLiveVerified = false,
                posTrustedKeyLiveError = liveFailureMsg,
            ),
        )
        var recheckCount = 0
        var exportedKeyId: String? = null
        var clearCount = 0

        composeRule.setContent {
            AdminAppTheme {
                SecuritySettingsScreen(
                    uiState = uiState,
                    onNavigateBack = {},
                    onLockApp = {},
                    onChangePin = { _, _, _ -> },
                    onRequestGenerateNewKey = {},
                    onRequestKeyAction = { _, _ -> },
                    onRequestVerifyPosTrustedKey = { _, _, _ -> },
                    onRequestClearPosTrustedKey = { clearCount++ },
                    onExportPublicKey = { exportedKeyId = it },
                    onDismissExportedPublicKey = {},
                    onConfirmPendingKeyAction = { _, _ -> },
                    onDismissPendingKeyAction = {},
                    onRecheckPosTrustedKey = { recheckCount++ },
                )
            }
        }

        // Stored attestation saja TIDAK boleh menampilkan status terverifikasi jika live self-test gagal.
        composeRule.onNodeWithTag("security_pos_trusted_key_status").performScrollTo()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("security_pos_trusted_key_status")) and
                hasText("Belum dihubungkan", substring = true),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("security_pos_trusted_key_status")) and
                hasText("Terhubung dan sudah terverifikasi", substring = true),
            useUnmergedTree = true,
        ).assertDoesNotExist()

        // Detail diagnostik tetap tersedia bagi pengembang di dalam "Informasi Teknis".
        composeRule.onNodeWithTag("pos_trusted_key_tech_details_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("pos_trusted_key_tech_details_content")) and
                hasText(liveFailureMsg, substring = true),
            useUnmergedTree = true,
        ).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("export_public_key_$keyId").performScrollTo().performClick()
        assertEquals(keyId, exportedKeyId)

        composeRule.onNodeWithTag("pos_trusted_key_recheck_button").performScrollTo().performClick()
        assertEquals(1, recheckCount)

        composeRule.onNodeWithTag("pos_trusted_key_clear_button").performScrollTo().performClick()
        assertEquals(1, clearCount)

        // Setelah live self-test lulus, baru status terverifikasi tampil.
        uiState = uiState.copy(posTrustedKeyLiveVerified = true, posTrustedKeyLiveError = null)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("security_pos_trusted_key_status").performScrollTo()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("security_pos_trusted_key_status")) and
                hasText("Terhubung dan sudah terverifikasi", substring = true),
            useUnmergedTree = true,
        ).assertIsDisplayed()
    }

    @Test
    fun `security settings blocks verification and explains mismatch when active key differs from pos release`() {
        val kp = generateEcP256KeyPair()
        val spki = Base64.getEncoder().encodeToString(kp.public.encoded)
        val activeKeyId = "adm-24b11222fbd7"
        val activeFp = "a".repeat(64)
        val retiredKeyId = PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_KEY_ID
        val retiredFp = PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_FINGERPRINT_SHA256
        val activeKey = SigningKey(
            id = "sk-active",
            keyId = activeKeyId,
            keyRole = SigningKeyRole.ADMIN_SIGNING,
            algorithm = PosTrustedKeyProvisioningContract.REQUIRED_ALGORITHM,
            publicKeyPem = null,
            publicKeyFingerprint = activeFp,
            keystoreAlias = "admin_signing_$activeKeyId",
            status = SigningKeyStatus.ACTIVE,
            validFrom = nowMs,
            validUntil = null,
            rootCertificate = null,
            createdAt = nowMs,
            updatedAt = nowMs,
        )
        val retiredKey = SigningKey(
            id = "sk-retired",
            keyId = retiredKeyId,
            keyRole = SigningKeyRole.ADMIN_SIGNING,
            algorithm = PosTrustedKeyProvisioningContract.REQUIRED_ALGORITHM,
            publicKeyPem = null,
            publicKeyFingerprint = retiredFp,
            keystoreAlias = "admin_signing_$retiredKeyId",
            status = SigningKeyStatus.RETIRED,
            validFrom = nowMs - 10_000L,
            validUntil = nowMs - 1_000L,
            rootCertificate = null,
            createdAt = nowMs - 10_000L,
            updatedAt = nowMs - 1_000L,
        )

        composeRule.setContent {
            AdminAppTheme {
                SecuritySettingsScreen(
                    uiState = SecurityUiState(
                        sessionState = AdminSessionState.Unlocked(unlockedAtEpochMs = nowMs),
                        activeSigningKeyId = activeKeyId,
                        deviceStatus = AdministratorDeviceStatus.ACTIVE,
                        signingKeys = listOf(retiredKey, activeKey),
                    ),
                    onNavigateBack = {},
                    onLockApp = {},
                    onChangePin = { _, _, _ -> },
                    onRequestGenerateNewKey = {},
                    onRequestKeyAction = { _, _ -> },
                    onRequestVerifyPosTrustedKey = { _, _, _ -> },
                    onRequestClearPosTrustedKey = {},
                    onExportPublicKey = {},
                    onDismissExportedPublicKey = {},
                    onConfirmPendingKeyAction = { _, _ -> },
                    onDismissPendingKeyAction = {},
                    onRecheckPosTrustedKey = {},
                )
            }
        }

        // Tidak boleh menampilkan istilah "fail-closed" kepada pengguna.
        composeRule.onNode(hasText("fail-closed", substring = true, ignoreCase = true)).assertDoesNotExist()

        // Kunci aktif dan lama dibedakan dengan bahasa pengguna, kunci RETIRED tidak punya tombol Aktifkan.
        composeRule.onNode(hasText("Kunci Aktif", substring = true)).performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasText("Kunci Lama", substring = true)).performScrollTo().assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("signing_key_row_$retiredKeyId")) and
                hasText("Tidak digunakan lagi", substring = true),
            useUnmergedTree = true,
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("activate_key_$retiredKeyId").assertDoesNotExist()

        // Peringatan ketidakcocokan kunci dan petunjuk rebuild POS tampil jelas.
        composeRule.onNodeWithTag("security_pos_trusted_key_status").performScrollTo()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("security_pos_trusted_key_status")) and
                hasText("Belum dapat dihubungkan. POS Parfum masih menggunakan kunci Administrator lama", substring = true),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("security_pos_trusted_key_status")) and
                hasText("Perlu pembaruan kunci pada POS Parfum dan pembuatan ulang APK POS", substring = true),
            useUnmergedTree = true,
        ).assertIsDisplayed()

        // Tombol "Isi Pin Metadata POS Release" mengisi metadata POS Release yang benar, bukan kunci aktif Admin.
        composeRule.onNodeWithTag("pos_trusted_key_fill_pin_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pos_trusted_key_loaded_summary").performScrollTo().assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("pos_trusted_key_loaded_summary")) and
                hasText(retiredKeyId, substring = true),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("pos_trusted_key_loaded_summary")) and
                hasText(PosTrustedKeyProvisioningContract.REQUIRED_ALGORITHM, substring = true),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("pos_trusted_key_loaded_summary")) and
                hasText(retiredFp, substring = true),
            useUnmergedTree = true,
        ).assertIsDisplayed()

        // Checkbox tetap dapat dicentang dan dilepas saat mismatch, namun tombol verifikasi tetap nonaktif.
        composeRule.onNodeWithTag("pos_trusted_key_spki_input").performScrollTo().performTextInput(spki)
        val consentNode = composeRule.onNodeWithTag("pos_trusted_key_consent_checkbox").performScrollTo()
        consentNode.assertIsOff().performClick()
        consentNode.assertIsOn()
        composeRule.onNodeWithTag("pos_trusted_key_verify_blocked_hint").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("pos_trusted_key_verify_button").performScrollTo().assertIsNotEnabled()
        consentNode.performScrollTo().performClick()
        consentNode.assertIsOff()

        // Informasi Teknis tetap menyediakan ID, fingerprint, algoritma, dan format SPKI.
        composeRule.onNodeWithTag("pos_trusted_key_tech_details_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("pos_trusted_key_tech_details_content")) and
                hasText(retiredFp, substring = true) and
                !hasTestTag("pos_trusted_key_fingerprint_input"),
            useUnmergedTree = true,
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("pos_trusted_key_tech_details_content")) and
                hasText("X.509 SPKI", substring = true),
            useUnmergedTree = true,
        ).performScrollTo().assertIsDisplayed()
        // ID dan fingerprint input POS berisi metadata POS Release, bukan kunci aktif Admin.
        composeRule.onNode(
            hasTestTag("pos_trusted_key_id_input") and hasText(retiredKeyId, substring = true),
        ).assertExists()
        composeRule.onNode(
            hasTestTag("pos_trusted_key_id_input") and hasText(activeKeyId, substring = true),
        ).assertDoesNotExist()
        composeRule.onNode(
            hasTestTag("pos_trusted_key_fingerprint_input") and hasText(retiredFp, substring = true),
        ).assertExists()
        composeRule.onNode(
            hasTestTag("pos_trusted_key_fingerprint_input") and hasText(activeFp, substring = true),
        ).assertDoesNotExist()
    }

    @Test
    fun `consent checkbox toggles via label and checkbox row updates verify button and rejects invalid spki`() {
        val kp = generateEcP256KeyPair()
        val spki = Base64.getEncoder().encodeToString(kp.public.encoded)
        val pinnedKeyId = PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_KEY_ID
        val pinnedFp = PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_FINGERPRINT_SHA256
        val activeKey = SigningKey(
            id = "sk-pinned",
            keyId = pinnedKeyId,
            keyRole = SigningKeyRole.ADMIN_SIGNING,
            algorithm = PosTrustedKeyProvisioningContract.REQUIRED_ALGORITHM,
            publicKeyPem = null,
            publicKeyFingerprint = pinnedFp,
            keystoreAlias = "admin_signing_$pinnedKeyId",
            status = SigningKeyStatus.ACTIVE,
            validFrom = nowMs,
            validUntil = null,
            rootCertificate = null,
            createdAt = nowMs,
            updatedAt = nowMs,
        )

        composeRule.setContent {
            AdminAppTheme {
                SecuritySettingsScreen(
                    uiState = SecurityUiState(
                        sessionState = AdminSessionState.Unlocked(unlockedAtEpochMs = nowMs),
                        activeSigningKeyId = pinnedKeyId,
                        deviceStatus = AdministratorDeviceStatus.ACTIVE,
                        signingKeys = listOf(activeKey),
                    ),
                    onNavigateBack = {},
                    onLockApp = {},
                    onChangePin = { _, _, _ -> },
                    onRequestGenerateNewKey = {},
                    onRequestKeyAction = { _, _ -> },
                    onRequestVerifyPosTrustedKey = { _, _, _ -> },
                    onRequestClearPosTrustedKey = {},
                    onExportPublicKey = {},
                    onDismissExportedPublicKey = {},
                    onConfirmPendingKeyAction = { _, _ -> },
                    onDismissPendingKeyAction = {},
                    onRecheckPosTrustedKey = {},
                )
            }
        }

        val consentNode = composeRule.onNodeWithTag("pos_trusted_key_consent_checkbox")
        val verifyButton = composeRule.onNodeWithTag("pos_trusted_key_verify_button")

        // Sebelum data diisi, checkbox tetap dapat dicentang dan dilepas (tidak terkunci validasi).
        consentNode.performScrollTo().assertIsOff().performClick().assertIsOn()
        verifyButton.performScrollTo().assertIsNotEnabled()
        // Sentuhan pada area label (sisi kanan baris) juga harus melepas centang.
        consentNode.performScrollTo().performTouchInput { click(Offset(width * 0.75f, height * 0.5f)) }
        consentNode.assertIsOff()

        // Isi metadata POS Release dan SPKI tidak valid -> error tampil, checkbox tetap dapat diubah, verify tetap nonaktif.
        composeRule.onNodeWithTag("pos_trusted_key_fill_pin_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("pos_trusted_key_spki_input").performScrollTo().performTextInput("bukan-spki-valid")
        composeRule.onNode(hasText("Format Kunci Publik tidak sesuai", substring = true)).performScrollTo().assertIsDisplayed()
        consentNode.performScrollTo().assertIsOff().performTouchInput { click(Offset(width * 0.75f, height * 0.5f)) }
        consentNode.assertIsOn()
        verifyButton.performScrollTo().assertIsNotEnabled()

        // Ganti dengan SPKI EC P-256 valid -> centang langsung mengaktifkan tombol, lepas centang langsung menonaktifkan.
        composeRule.onNodeWithTag("pos_trusted_key_spki_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("pos_trusted_key_spki_input").performScrollTo().performTextInput(spki)
        consentNode.performScrollTo().assertIsOff()
        verifyButton.performScrollTo().assertIsNotEnabled()
        consentNode.performScrollTo().performTouchInput { click(Offset(width * 0.75f, height * 0.5f)) }
        consentNode.assertIsOn()
        verifyButton.performScrollTo().assertIsEnabled()
        consentNode.performScrollTo().performClick()
        consentNode.assertIsOff()
        verifyButton.performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun `shared preferences attestation store persists public metadata without private keys and clears fail closed`() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val prefs = context.getSharedPreferences("pos_trusted_key_provisioning", Context.MODE_PRIVATE)
            prefs.edit().clear().commit()

            val kp = generateEcP256KeyPair()
            val wrongKp = generateEcP256KeyPair()
            val fp = PosQrSignatureVerifier.sha256Hex(kp.public.encoded)
            val spki = Base64.getEncoder().encodeToString(kp.public.encoded)
            val keyId = PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_KEY_ID
            val activeKey = SigningKey(
                id = UUID.randomUUID().toString(),
                keyId = keyId,
                keyRole = SigningKeyRole.ADMIN_SIGNING,
                algorithm = PosTrustedKeyProvisioningContract.REQUIRED_ALGORITHM,
                publicKeyPem = null,
                publicKeyFingerprint = fp,
                keystoreAlias = "admin_signing_$keyId",
                status = SigningKeyStatus.ACTIVE,
                validFrom = nowMs,
                validUntil = null,
                rootCertificate = null,
                createdAt = nowMs,
                updatedAt = nowMs,
            )

            val store1 = SharedPreferencesPosTrustedKeyAttestationStore(context)
            val signingService = EcTestSigningService(mapOf(activeKey.keystoreAlias!! to kp))
            val audit = RecordingAuditService()
            val keyRepo = InMemorySigningKeyRepo(listOf(activeKey))
            val proof = ReauthenticationProof(nowMs - 1_000L, nowMs + 60_000L)

            val gate1 = VerifiedPosTrustedKeyProvisioningGate(store1, signingService)
            assertEquals(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                (gate1.verifyTrustedForPos(activeKey) as DomainResult.Failure).error.code,
            )

            val recordUseCase = RecordPosTrustedKeyAttestationUseCase(
                signingKeyRepository = keyRepo,
                signingService = signingService,
                attestationStore = store1,
                auditService = audit,
                clockEpochMs = { nowMs },
            )
            val clearUseCase = ClearPosTrustedKeyAttestationUseCase(
                attestationStore = store1,
                auditService = audit,
                clockEpochMs = { nowMs },
            )

            val badRes = recordUseCase(
                reauthProof = proof,
                posEmbeddedKeyId = keyId,
                posEmbeddedPublicKeyPemOrSpkiB64 = Base64.getEncoder().encodeToString(wrongKp.public.encoded),
                posEmbeddedFingerprintSha256 = PosQrSignatureVerifier.sha256Hex(wrongKp.public.encoded),
            )
            assertEquals(DomainErrorCode.BINDING_MISMATCH, (badRes as DomainResult.Failure).error.code)
            assertNull(store1.load())

            val okRes = recordUseCase(
                reauthProof = proof,
                posEmbeddedKeyId = keyId,
                posEmbeddedPublicKeyPemOrSpkiB64 = spki,
                posEmbeddedFingerprintSha256 = fp,
            )
            assertTrue(okRes is DomainResult.Success)

            // Tidak boleh ada private key atau secret tersimpan di SharedPreferences.
            val allKeys = prefs.all.keys.map { it.lowercase() }
            assertFalse(allKeys.any { it.contains("private") || it.contains("secret") || it.contains("pin") })

            // Simulasi restart dengan instance store & gate baru.
            val store2 = SharedPreferencesPosTrustedKeyAttestationStore(context)
            val gate2 = VerifiedPosTrustedKeyProvisioningGate(store2, signingService)
            assertTrue(gate2.verifyTrustedForPos(activeKey) is DomainResult.Success)

            // Hapus attestation dengan reauth -> kembali fail-closed.
            assertTrue(clearUseCase(proof, "Uji pencabutan") is DomainResult.Success)
            assertNull(store2.load())
            assertEquals(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                (gate2.verifyTrustedForPos(activeKey) as DomainResult.Failure).error.code,
            )
        }

    @Test
    fun `pos trusted key form prefills only pinned metadata requires explicit consent and shows reauth summary`() {
        val kp = generateEcP256KeyPair()
        val spki = Base64.getEncoder().encodeToString(kp.public.encoded)
        val pinnedKeyId = PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_KEY_ID
        val pinnedFp = PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_FINGERPRINT_SHA256
        var submittedTriple: Triple<String, String, String>? = null
        var uiState by mutableStateOf(
            SecurityUiState(
                sessionState = AdminSessionState.Unlocked(unlockedAtEpochMs = nowMs),
                activeSigningKeyId = pinnedKeyId,
                deviceStatus = AdministratorDeviceStatus.ACTIVE,
            ),
        )

        composeRule.setContent {
            AdminAppTheme {
                SecuritySettingsScreen(
                    uiState = uiState,
                    onNavigateBack = {},
                    onLockApp = {},
                    onChangePin = { _, _, _ -> },
                    onRequestGenerateNewKey = {},
                    onRequestKeyAction = { _, _ -> },
                    onRequestVerifyPosTrustedKey = { keyId, pub, fp ->
                        submittedTriple = Triple(keyId, pub, fp)
                        uiState = uiState.copy(
                            pendingKeyAction = PendingKeyAction.VerifyPosTrustedKey(keyId, pub, fp),
                        )
                    },
                    onRequestClearPosTrustedKey = {},
                    onExportPublicKey = {},
                    onDismissExportedPublicKey = {},
                    onConfirmPendingKeyAction = { _, _ -> },
                    onDismissPendingKeyAction = { uiState = uiState.copy(pendingKeyAction = null) },
                    onRecheckPosTrustedKey = {},
                )
            }
        }

        // Prefill hanya mengisi key_id dan fingerprint metadata POS Release, TIDAK mengarang SPKI.
        composeRule.onNodeWithTag("pos_trusted_key_fill_pin_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("pos_trusted_key_verify_button").performScrollTo().assertIsNotEnabled()

        // Isi SPKI asli: tombol tetap nonaktif sebelum operator mencentang persetujuan eksplisit.
        composeRule.onNodeWithTag("pos_trusted_key_spki_input").performScrollTo().performTextInput(spki)
        composeRule.onNodeWithTag("pos_trusted_key_verify_button").performScrollTo().assertIsNotEnabled()

        // Setelah persetujuan dicentang, tombol aktif dan membuka dialog reauth dengan ringkasan data.
        composeRule.onNodeWithTag("pos_trusted_key_consent_checkbox").performScrollTo().performClick()
        composeRule.onNodeWithTag("pos_trusted_key_verify_button").performScrollTo().assertIsEnabled().performClick()

        composeRule.waitForIdle()
        assertEquals(Triple(pinnedKeyId, spki, pinnedFp), submittedTriple)
        composeRule.onNodeWithTag("reauth_pos_key_summary").assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("reauth_pos_key_summary")) and hasText(pinnedKeyId, substring = true),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("reauth_pos_key_summary")) and hasText(pinnedFp, substring = true),
            useUnmergedTree = true,
        ).assertIsDisplayed()
    }

    private fun generateEcP256KeyPair(): KeyPair {
        val gen = KeyPairGenerator.getInstance("EC")
        gen.initialize(ECGenParameterSpec("secp256r1"))
        return gen.generateKeyPair()
    }

    private class InMemorySigningKeyRepo(
        private val keys: List<SigningKey>,
    ) : SigningKeyRepository {
        override suspend fun saveMetadata(signingKey: SigningKey): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun updateMetadata(signingKey: SigningKey): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun getByKeyId(keyId: String): DomainResult<SigningKey?> =
            DomainResult.Success(keys.firstOrNull { it.keyId == keyId })
        override suspend fun getByStatus(status: SigningKeyStatus): DomainResult<List<SigningKey>> =
            DomainResult.Success(keys.filter { it.status == status })
        override fun observeAll(): Flow<List<SigningKey>> = flowOf(keys)
        override suspend fun count(): DomainResult<Int> = DomainResult.Success(keys.size)
    }

    private class RecordingAuditService : AuditService {
        override suspend fun record(request: AuditRecordRequest): DomainResult<AuditEvent> =
            DomainResult.Success(
                AuditEvent(
                    id = UUID.randomUUID().toString(),
                    eventId = UUID.randomUUID().toString(),
                    actorType = request.actorType,
                    actorId = request.actorId,
                    action = request.action,
                    entityType = request.entityType,
                    entityId = request.entityId,
                    outcome = request.outcome,
                    reason = request.reason,
                    metadataJson = request.metadataJson,
                    occurredAt = 1_735_000_200_000L,
                    previousEventDigest = null,
                    eventDigest = "0".repeat(64),
                ),
            )

        override suspend fun <T> executeWithAudit(
            mutation: suspend () -> DomainResult<T>,
            auditRequestBuilder: (T) -> AuditRecordRequest,
        ): DomainResult<AuditedTransactionResult<T>> {
            val res = mutation()
            if (res is DomainResult.Failure) return res
            val value = (res as DomainResult.Success).value
            val audit = (record(auditRequestBuilder(value)) as DomainResult.Success).value
            return DomainResult.Success(AuditedTransactionResult(value, audit))
        }
    }

    private class EcTestSigningService(
        private val keysByAlias: Map<String, KeyPair>,
    ) : SigningService {
        override fun getActiveKeyMetadata(): DomainResult<PublicKeyExport?> = DomainResult.Success(null)
        override fun generateAdminSigningKey(keyId: String): DomainResult<KeyCreationResult> = error("unused")
        override fun exportPublicKey(keyId: String, keystoreAlias: String): DomainResult<PublicKeyExport> = error("unused")
        override fun isKeyAvailable(keystoreAlias: String): Boolean = keysByAlias.containsKey(keystoreAlias)
        override fun sign(keyId: String, keystoreAlias: String, canonicalPayload: ByteArray): DomainResult<SigningPayloadResult> =
            DomainResult.Failure(DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "unused"))

        override fun signPosCanonicalResponse(
            keyId: String,
            keystoreAlias: String,
            canonicalPayload: ByteArray,
        ): DomainResult<SigningPayloadResult> {
            val kp = keysByAlias[keystoreAlias]
                ?: return DomainResult.Failure(DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "missing key"))
            val sig = Signature.getInstance("SHA256withECDSA")
            sig.initSign(kp.private)
            sig.update(canonicalPayload)
            val der = sig.sign()
            return DomainResult.Success(
                SigningPayloadResult(
                    keyId = keyId,
                    signatureBase64 = Base64.getUrlEncoder().withoutPadding().encodeToString(der),
                    algorithm = "ECDSA_P256",
                    digestAlgorithm = "SHA256withECDSA",
                ),
            )
        }

        override fun verifyRootAuthorization(authorizationEnvelope: RootAuthorizationEnvelope): DomainResult<RootAuthorizationVerification> =
            DomainResult.Failure(DomainError(DomainErrorCode.RECOVERY_NOT_AUTHORIZED, "unused"))

        override fun activateNewAdministratorKey(authorizationEnvelope: RootAuthorizationEnvelope): DomainResult<PublicKeyExport> =
            DomainResult.Failure(DomainError(DomainErrorCode.RECOVERY_NOT_AUTHORIZED, "unused"))

        override fun deleteUncommittedKey(keystoreAlias: String): DomainResult<Unit> = DomainResult.Success(Unit)
    }
}
