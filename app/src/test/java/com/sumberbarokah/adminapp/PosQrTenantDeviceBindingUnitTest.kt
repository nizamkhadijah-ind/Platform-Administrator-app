package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.core.qr.LaundryQrParser
import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.LengthPrefixedUtf8Codec
import com.sumberbarokah.adminapp.core.qr.PosLegacyQrParser
import com.sumberbarokah.adminapp.core.qr.PosV2QrParser
import com.sumberbarokah.adminapp.core.qr.QrClock
import com.sumberbarokah.adminapp.core.security.PendingPosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.domain.model.AdminSecurityState
import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceBindingAction
import com.sumberbarokah.adminapp.domain.model.DeviceBindingHistory
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.IssuanceRequest
import com.sumberbarokah.adminapp.domain.model.IssuanceRequestStatus
import com.sumberbarokah.adminapp.domain.model.KeyCreationResult
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocation
import com.sumberbarokah.adminapp.domain.model.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.domain.model.PaymentMethod
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.PlanStatus
import com.sumberbarokah.adminapp.domain.model.PlanType
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductRelatedCounts
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.model.PublicKeyExport
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationEnvelope
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationVerification
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyRole
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.model.SigningPayloadResult
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.SubscriptionSource
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantRelatedCounts
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.repository.DeviceRepository
import com.sumberbarokah.adminapp.domain.repository.LicenseRepository
import com.sumberbarokah.adminapp.domain.repository.PaymentRepository
import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryPage
import com.sumberbarokah.adminapp.domain.usecase.device.AuthorizeDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.DeleteRejectedDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.DeviceAuditActions
import com.sumberbarokah.adminapp.domain.usecase.device.RegisterOrResolveDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RejectDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.qr.BindPosTenantAndDeviceFromQrUseCase
import com.sumberbarokah.adminapp.domain.usecase.qr.BindPosTenantAndDeviceRequest
import com.sumberbarokah.adminapp.domain.usecase.qr.IssuePosQrResponseUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.CreateOrResolveTenantFromProductRequestUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.TenantAuditActions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class PosQrTenantDeviceBindingUnitTest {

    private var clockNowMs = 1_735_000_100_000L
    private val issuedAtMs = 1_735_000_000_000L
    private val expiresAtMs = 1_735_000_600_000L
    private val reqId1 = "11111111-2222-4333-8444-555555555555"
    private val reqId2 = "22222222-3333-4444-8555-666666666666"
    private val posTenantId1 = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
    private val posTenantId2 = "bbbbbbbb-cccc-4ddd-8eee-ffffffffffff"
    private val deviceId1 = "pos-dev-01"
    private val deviceId2 = "pos-dev-02"
    private val fp1 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    private val challenge1 = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(32) { i -> (i + 3).toByte() })
    private val challenge2 = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(32) { i -> (i + 15).toByte() })

    private val signingPairsByDevice = mutableMapOf<String, KeyPair>()
    private val ecdhPairsByRequest = mutableMapOf<String, KeyPair>()

    private fun posWire(
        requestId: String = reqId1,
        challengeId: String = challenge1,
        tenantId: String = posTenantId1,
        deviceId: String = deviceId1,
        requestType: String = "REGISTER_TENANT",
        currentSequence: Long = 0L,
        expMs: Long = expiresAtMs,
    ): String {
        fun newP256Pair(): KeyPair = KeyPairGenerator.getInstance("EC").run {
            initialize(ECGenParameterSpec("secp256r1"))
            generateKeyPair()
        }
        val signingPair = signingPairsByDevice.getOrPut(deviceId, ::newP256Pair)
        val ecdhPair = ecdhPairsByRequest.getOrPut(requestId, ::newP256Pair)
        fun b64(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        val signingSpki = b64(signingPair.public.encoded)
        val ecdhSpki = b64(ecdhPair.public.encoded)
        val signingFingerprint = MessageDigest.getInstance("SHA-256")
            .digest(signingPair.public.encoded).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val baseFields = listOf(
            "schema_version" to "v2",
            "request_id" to requestId,
            "challenge_id" to challengeId,
            "issued_at" to issuedAtMs.toString(),
            "expires_at" to expMs.toString(),
            "product_id" to PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
            "tenant_id" to tenantId,
            "device_id" to deviceId,
            "device_fingerprint" to fp1,
            "request_type" to requestType,
            "current_sequence" to currentSequence.toString(),
            "device_signing_public_key_spki_b64" to signingSpki,
            "device_signing_key_fingerprint_sha256" to signingFingerprint,
            "request_ecdh_public_key_spki_b64" to ecdhSpki,
            "catalog_version" to "test-catalog-v2",
            "catalog_asset_sha256" to "a".repeat(64),
        )
        val pairingDigest = MessageDigest.getInstance("SHA-256").digest(
            "POS-PARFUM-PAIRING-V2\n".toByteArray(Charsets.UTF_8) +
                LengthPrefixedUtf8Codec.encodeOrderedFields(baseFields),
        )
        val pairingNumber = (
            ((pairingDigest[0].toLong() and 0xffL) shl 24) or
                ((pairingDigest[1].toLong() and 0xffL) shl 16) or
                ((pairingDigest[2].toLong() and 0xffL) shl 8) or
                (pairingDigest[3].toLong() and 0xffL)
            ) % 100_000_000L
        val pairingCode = pairingNumber.toString().padStart(8, '0')
        val signedFields = baseFields + ("pairing_code" to pairingCode)
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(signingPair.private)
        signer.update(LengthPrefixedUtf8Codec.encodeOrderedFields(signedFields))
        val wireFields = signedFields + ("request_signature_b64url" to b64(signer.sign()))
        val payload = b64(LengthPrefixedUtf8Codec.encodeOrderedFields(wireFields))
        return "POSQR-REQ|v2|$payload"
    }

    private fun validProof(): ReauthenticationProof =
        ReauthenticationProof(verifiedAtEpochMs = clockNowMs - 1_000L, expiresAtEpochMs = clockNowMs + 60_000L)

    @Test
    fun newPosQr_createsTenantWithExactPosTenantIdAndDistinctCentralId_andPendingDeviceWithHistoryAndAudit() = runBlocking {
        val env = BindingTestEnv()
        env.seedPosProductEnabled()

        val result = env.bindUseCase(
            BindPosTenantAndDeviceRequest(
                rawQrString = posWire(),
                tenantDisplayName = "Toko Parfum Melati",
                deviceLabel = "Kasir Depan",
                appVersion = "1.0.0",
            ),
        )
        assertTrue(result is DomainResult.Success)
        val bound = (result as DomainResult.Success).value

        // 1. tenant_id wajib sama persis dengan QR Request; centralBusinessId wajib UUID berbeda.
        assertEquals(posTenantId1, bound.tenantId)
        assertNotEquals(bound.tenantId, bound.centralBusinessId)
        assertEquals(PlatformProductIds.POS_PARFUM, bound.productId)
        assertEquals(CustomerModel.STANDARD_SUBSCRIPTION, bound.customerModel)
        assertEquals(TenantStatus.ACTIVE, bound.tenantStatus)
        assertFalse(bound.tenantResolvedExisting)

        // 2. Perangkat baru wajib PENDING (bukan auto-ACTIVE) dan terikat ke (POS_PARFUM, tenantId, deviceId).
        assertEquals(deviceId1, bound.device.deviceId)
        assertEquals(PlatformProductIds.POS_PARFUM, bound.device.productId)
        assertEquals(posTenantId1, bound.device.tenantId)
        assertEquals(DeviceStatus.PENDING, bound.device.status)
        assertFalse(bound.deviceResolvedExisting)

        assertEquals(1, env.tenantRepo.tenants.size)
        assertEquals(1, env.deviceRepo.devices.size)
        assertEquals(1, env.deviceRepo.histories.size)
        assertEquals(DeviceBindingAction.REGISTERED, env.deviceRepo.histories.single().action)
        assertTrue(env.auditRepo.events.any { it.action == TenantAuditActions.TENANT_CREATED_FROM_PRODUCT_REQUEST && it.outcome == AuditOutcome.SUCCESS })
        assertTrue(env.auditRepo.events.any { it.action == DeviceAuditActions.DEVICE_REGISTERED_FROM_PRODUCT_REQUEST && it.outcome == AuditOutcome.SUCCESS })
    }

    @Test
    fun repeatedRegistration_forSameTenantAndDevice_isIdempotentWithoutDuplicates() = runBlocking {
        val env = BindingTestEnv()
        env.seedPosProductEnabled()

        val first = (env.bindUseCase(BindPosTenantAndDeviceRequest(posWire(), tenantDisplayName = "Toko A")) as DomainResult.Success).value
        val second = (env.bindUseCase(BindPosTenantAndDeviceRequest(posWire(requestId = reqId2, challengeId = challenge2), tenantDisplayName = "Toko A Baru")) as DomainResult.Success).value

        assertEquals(first.centralBusinessId, second.centralBusinessId)
        assertEquals(first.tenantId, second.tenantId)
        assertEquals(first.device.id, second.device.id)
        assertTrue(second.tenantResolvedExisting)
        assertTrue(second.deviceResolvedExisting)
        assertEquals(1, env.tenantRepo.tenants.size)
        assertEquals(1, env.deviceRepo.devices.size)
        assertEquals(1, env.deviceRepo.histories.size)
    }

    @Test
    fun tenantProductOrCustomerModelConflict_isRejectedAndAuditedAsFailure() = runBlocking {
        // Konflik product_id
        val env1 = BindingTestEnv()
        env1.seedPosProductEnabled()
        env1.tenantRepo.tenants["foreign-cbid"] = Tenant(
            id = "foreign-cbid",
            tenantId = posTenantId1,
            productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
            customerModel = CustomerModel.PERFUME_PARTNER_CREDIT,
            displayName = "Zamira Outlet",
            ownerName = null,
            contactPhone = null,
            email = null,
            businessReference = null,
            status = TenantStatus.ACTIVE,
            notes = null,
            createdAt = issuedAtMs,
            updatedAt = issuedAtMs,
        )
        val res1 = env1.bindUseCase(BindPosTenantAndDeviceRequest(posWire()))
        assertEquals(DomainErrorCode.CONFLICT, res1.errorOrNull()?.code)
        assertTrue(env1.deviceRepo.devices.isEmpty())
        assertTrue(
            env1.auditRepo.events.any {
                it.action == TenantAuditActions.TENANT_IDENTITY_CONFLICT && it.outcome == AuditOutcome.FAILURE
            },
        )

        // Konflik customer_model pada produk POS_PARFUM
        val env2 = BindingTestEnv()
        env2.seedPosProductEnabled()
        env2.tenantRepo.tenants["mismatch-model-cbid"] = Tenant(
            id = "mismatch-model-cbid",
            tenantId = posTenantId1,
            productId = PlatformProductIds.POS_PARFUM,
            customerModel = CustomerModel.PERFUME_PARTNER_CREDIT,
            displayName = "Salah Model",
            ownerName = null,
            contactPhone = null,
            email = null,
            businessReference = null,
            status = TenantStatus.ACTIVE,
            notes = null,
            createdAt = issuedAtMs,
            updatedAt = issuedAtMs,
        )
        val res2 = env2.bindUseCase(BindPosTenantAndDeviceRequest(posWire()))
        assertEquals(DomainErrorCode.CONFLICT, res2.errorOrNull()?.code)
        assertTrue(
            env2.auditRepo.events.any {
                it.action == TenantAuditActions.TENANT_IDENTITY_CONFLICT && it.outcome == AuditOutcome.FAILURE
            },
        )
    }

    @Test
    fun crossTenantOrCrossProductDeviceConflict_isRejectedWithBindingMismatchAndFailureAudit() = runBlocking {
        val env = BindingTestEnv()
        env.seedPosProductEnabled()
        env.deviceRepo.devices["existing-other-tenant"] = Device(
            id = "existing-other-tenant",
            deviceId = deviceId1,
            productId = PlatformProductIds.POS_PARFUM,
            tenantId = posTenantId2,
            deviceLabel = "Tenant Lain",
            appVersion = "1.0.0",
            contractVersion = "v1",
            status = DeviceStatus.ACTIVE,
            firstSeenAt = issuedAtMs,
            authorizedAt = issuedAtMs,
            revokedAt = null,
            createdAt = issuedAtMs,
            updatedAt = issuedAtMs,
        )

        val res = env.bindUseCase(BindPosTenantAndDeviceRequest(posWire(tenantId = posTenantId1, deviceId = deviceId1)))
        assertEquals(DomainErrorCode.BINDING_MISMATCH, res.errorOrNull()?.code)
        assertEquals(0, env.tenantRepo.tenants.size)
        assertTrue(
            env.auditRepo.events.any {
                it.action == DeviceAuditActions.DEVICE_BINDING_CONFLICT && it.outcome == AuditOutcome.FAILURE
            },
        )
    }

    @Test
    fun suspendedAndRevokedDevices_areRejectedWithoutAutoReactivation() = runBlocking {
        for (blockedStatus in listOf(DeviceStatus.SUSPENDED, DeviceStatus.REVOKED)) {
            val env = BindingTestEnv()
            env.seedPosProductEnabled()
            env.seedTenantAndPlan(maxDevices = 2)
            env.deviceRepo.devices["blocked-dev"] = Device(
                id = "blocked-dev",
                deviceId = deviceId1,
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId1,
                deviceLabel = "Kasir",
                appVersion = "1.0.0",
                contractVersion = "v1",
                status = blockedStatus,
                firstSeenAt = issuedAtMs,
                authorizedAt = issuedAtMs,
                revokedAt = if (blockedStatus == DeviceStatus.REVOKED) issuedAtMs else null,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )

            val inspect = env.bindUseCase.inspectBinding(posWire())
            assertEquals(DomainErrorCode.DEVICE_NOT_AUTHORIZED, inspect.errorOrNull()?.code)

            val bind = env.bindUseCase(BindPosTenantAndDeviceRequest(posWire()))
            assertEquals(DomainErrorCode.DEVICE_NOT_AUTHORIZED, bind.errorOrNull()?.code)
            assertEquals(blockedStatus, env.deviceRepo.devices["blocked-dev"]?.status)
            assertTrue(
                env.auditRepo.events.any {
                    it.action == BindPosTenantAndDeviceFromQrUseCase.AUDIT_ACTION_POS_QR_BINDING_REJECTED &&
                        it.outcome == AuditOutcome.FAILURE
                },
            )
        }
    }

    @Test
    fun maxDevicesQuota_enforcedWhenPlanPolicyExists() = runBlocking {
        val env = BindingTestEnv()
        env.seedPosProductEnabled()
        env.seedTenantAndPlan(maxDevices = 1)
        env.deviceRepo.devices["dev-active-1"] = Device(
            id = "dev-active-1",
            deviceId = deviceId1,
            productId = PlatformProductIds.POS_PARFUM,
            tenantId = posTenantId1,
            deviceLabel = "Kasir 1",
            appVersion = "1.0.0",
            contractVersion = "v1",
            status = DeviceStatus.ACTIVE,
            firstSeenAt = issuedAtMs,
            authorizedAt = issuedAtMs,
            revokedAt = null,
            createdAt = issuedAtMs,
            updatedAt = issuedAtMs,
        )

        val inspectSecond = env.bindUseCase.inspectBinding(posWire(deviceId = deviceId2))
        assertTrue(inspectSecond is DomainResult.Success)
        assertFalse((inspectSecond as DomainResult.Success).value.canRegisterAndBind)

        val secondBind = env.bindUseCase(BindPosTenantAndDeviceRequest(posWire(deviceId = deviceId2)))
        assertEquals(DomainErrorCode.CONFLICT, secondBind.errorOrNull()?.code)
        assertEquals(1, env.deviceRepo.devices.size)
        assertTrue(env.auditRepo.events.any { it.outcome == AuditOutcome.FAILURE })
    }

    @Test
    fun expiredReplayAndChallengeMismatch_areRejectedFailClosed() = runBlocking {
        val env = BindingTestEnv()
        env.seedPosProductEnabled()

        // 1. Expired
        val expiredWire = posWire(expMs = clockNowMs - 1L)
        assertEquals(DomainErrorCode.REQUEST_EXPIRED, env.bindUseCase(BindPosTenantAndDeviceRequest(expiredWire)).errorOrNull()?.code)

        // 2. Seed prior IssuanceRequest for reqId1
        val parsedValid = (env.parser.parse(posWire(reqId1, challenge1)) as com.sumberbarokah.adminapp.core.qr.QrParseOutcome.Valid).request
        env.licenseRepo.requests["POS_PARFUM|$reqId1"] = IssuanceRequest(
            id = "ir-1",
            requestId = reqId1,
            productId = PlatformProductIds.POS_PARFUM,
            tenantId = posTenantId1,
            deviceId = deviceId1,
            challengeDigest = IssuePosQrResponseUseCase.computeChallengeDigest(parsedValid.challengeId),
            requestDigest = IssuePosQrResponseUseCase.computeRequestDigest(parsedValid),
            contractVersion = "v1",
            receivedAt = issuedAtMs,
            expiresAt = expiresAtMs,
            status = IssuanceRequestStatus.ISSUED,
            rejectionCode = null,
            licenseRecordId = "lic-1",
            responseDigest = "resp-1",
            createdAt = issuedAtMs,
            updatedAt = issuedAtMs,
        )

        // Challenge mismatch -> REPLAY_DETECTED + audit FAILURE
        val wrongChallenge = posWire(requestId = reqId1, challengeId = challenge2)
        val challengeRes = env.bindUseCase(BindPosTenantAndDeviceRequest(wrongChallenge))
        assertEquals(DomainErrorCode.REPLAY_DETECTED, challengeRes.errorOrNull()?.code)
        assertTrue(
            env.auditRepo.events.any {
                it.action == BindPosTenantAndDeviceFromQrUseCase.AUDIT_ACTION_POS_QR_REPLAY_REJECTED &&
                    it.outcome == AuditOutcome.FAILURE
            },
        )

        // Replay payload mismatch (deviceId berbeda pada request_id sama)
        val payloadMismatch = posWire(requestId = reqId1, challengeId = challenge1, deviceId = deviceId2)
        assertEquals(DomainErrorCode.REPLAY_DETECTED, env.bindUseCase(BindPosTenantAndDeviceRequest(payloadMismatch)).errorOrNull()?.code)
    }

    @Test
    fun endToEndChain_bindAuthorizeIssue_enforcesSequenceIdempotencyAndTrustedKeyGate() = runBlocking {
        // 1. Dengan trusted key gate belum terprovision -> bind & authorize boleh, issue tetap SIGNING_UNAVAILABLE!
        val pendingGateEnv = BindingTestEnv(trustedGate = PendingPosTrustedKeyProvisioningGate())
        pendingGateEnv.seedPosProductEnabled()
        pendingGateEnv.seedSecurityKeysAndSubscription(maxDevices = 2)

        val bindOk = pendingGateEnv.bindUseCase(BindPosTenantAndDeviceRequest(posWire(currentSequence = 0L)))
        assertTrue(bindOk is DomainResult.Success)
        val pendingDevice = (bindOk as DomainResult.Success).value.device
        assertEquals(DeviceStatus.PENDING, pendingDevice.status)

        val authOk = pendingGateEnv.authorizeUseCase(pendingDevice.id, "Aktivasi kasir POS", validProof())
        assertTrue(authOk is DomainResult.Success)
        assertEquals(DeviceStatus.ACTIVE, (authOk as DomainResult.Success).value.status)

        val blockedIssue = pendingGateEnv.issueUseCase(posWire(currentSequence = 0L), validProof())
        assertEquals(DomainErrorCode.SIGNING_UNAVAILABLE, blockedIssue.errorOrNull()?.code)

        // 2. Dengan trusted key terverifikasi -> penerbitan sukses sequence 1 dan retry idempotent tetap sequence 1.
        val trustedEnv = BindingTestEnv()
        trustedEnv.seedPosProductEnabled()
        trustedEnv.seedSecurityKeysAndSubscription(maxDevices = 2)

        val bound = (trustedEnv.bindUseCase(BindPosTenantAndDeviceRequest(posWire(currentSequence = 0L))) as DomainResult.Success).value
        assertEquals(DeviceStatus.PENDING, bound.device.status)
        assertTrue(bound.canAuthorizeDevice)

        val authorized = (trustedEnv.authorizeUseCase(bound.device.id, "Otorisasi kasir", validProof()) as DomainResult.Success).value
        assertEquals(DeviceStatus.ACTIVE, authorized.status)

        val issued1 = (trustedEnv.issueUseCase(posWire(currentSequence = 0L), validProof()) as DomainResult.Success).value
        assertEquals(1L, issued1.payload.sequenceNumber)
        assertEquals(posTenantId1, issued1.payload.tenantId)
        assertNotEquals(bound.centralBusinessId, issued1.payload.tenantId)

        val retry1 = (trustedEnv.issueUseCase(posWire(currentSequence = 0L), validProof()) as DomainResult.Success).value
        assertTrue(retry1.isIdempotentRetry)
        assertEquals(issued1.wireResponse, retry1.wireResponse)
        assertEquals(1L, retry1.payload.sequenceNumber)
    }

    @Test
    fun midTransactionStorageFailure_rollsBackTenantDeviceHistoryAndAuditAtomically() = runBlocking {
        val env = BindingTestEnv()
        env.seedPosProductEnabled()
        env.deviceRepo.failNextInsert = true

        val res = env.bindUseCase(BindPosTenantAndDeviceRequest(posWire()))
        assertEquals(DomainErrorCode.STORAGE_FAILURE, res.errorOrNull()?.code)

        // Transaksi rollback harus memastikan tenant baru yang dibuat sebelum insert device juga ter-rollback.
        assertEquals(0, env.tenantRepo.tenants.size)
        assertEquals(0, env.deviceRepo.devices.size)
        assertEquals(0, env.deviceRepo.histories.size)
        assertEquals(0, env.auditRepo.events.size)
    }

    @Test
    fun laundryQrAndDisabledContract_remainBlockedAndDoNotMutateAnything() = runBlocking {
        val env = BindingTestEnv()
        env.seedPosProductEnabled()

        val laundryWire = LaundryQrParser.encodeToWire(
            requestId = reqId1,
            challengeId = challenge1,
            issuedAtEpochMs = issuedAtMs.toString(),
            expiresAtEpochMs = expiresAtMs.toString(),
            tenantId = posTenantId1,
            deviceId = "dev-$fp1".take(20),
            deviceFingerprint = fp1,
        )

        val inspectRes = env.bindUseCase.inspectBinding(laundryWire)
        assertEquals(DomainErrorCode.ADAPTER_UNAVAILABLE, inspectRes.errorOrNull()?.code)

        val bindRes = env.bindUseCase(BindPosTenantAndDeviceRequest(laundryWire))
        assertEquals(DomainErrorCode.ADAPTER_UNAVAILABLE, bindRes.errorOrNull()?.code)
        assertTrue(env.tenantRepo.tenants.isEmpty())
        assertTrue(env.deviceRepo.devices.isEmpty())
    }

    @Test
    fun rejectedDevice_staysBlockedOnQrScan_thenDeletedAllowsFreshPendingRegistrationWithSameDeviceId() = runBlocking {
        val env = BindingTestEnv()
        env.seedPosProductEnabled()
        env.seedSecurityKeysAndSubscription(maxDevices = 2)

        // 1. Scan QR awal -> registrasi device PENDING
        val initialBind = (env.bindUseCase(BindPosTenantAndDeviceRequest(posWire())) as DomainResult.Success).value
        val rejectedPending = initialBind.device
        assertEquals(DeviceStatus.PENDING, rejectedPending.status)
        assertEquals(deviceId1, rejectedPending.deviceId)

        // 2. Tolak perangkat -> status REJECTED
        val rejected = (env.rejectUseCase(rejectedPending.id, "Perangkat tidak dikenal kasir", validProof()) as DomainResult.Success).value
        assertEquals(DeviceStatus.REJECTED, rejected.status)

        // 3. Selama masih REJECTED (belum dihapus), inspectBinding & bindUseCase tetap diblokir.
        val inspectBlocked = env.bindUseCase.inspectBinding(
            posWire(requestId = reqId2, challengeId = challenge2),
        )
        assertEquals(DomainErrorCode.DEVICE_NOT_AUTHORIZED, inspectBlocked.errorOrNull()?.code)
        val bindBlocked = env.bindUseCase(
            BindPosTenantAndDeviceRequest(posWire(requestId = reqId2, challengeId = challenge2)),
        )
        assertEquals(DomainErrorCode.DEVICE_NOT_AUTHORIZED, bindBlocked.errorOrNull()?.code)
        assertEquals(DeviceStatus.REJECTED, env.deviceRepo.devices[rejected.id]?.status)

        // 4. Hapus perangkat REJECTED -> record & histori sendiri terhapus, audit DEVICE_DELETED & tenant/langganan tetap utuh.
        val deletedRes = env.deleteRejectedUseCase(rejected.id, "Dihapus untuk pendaftaran ulang", validProof())
        assertTrue(deletedRes is DomainResult.Success)
        assertNull(env.deviceRepo.devices[rejected.id])
        assertTrue(env.deviceRepo.histories.none { it.deviceIdRef == rejected.id })
        assertTrue(env.auditRepo.events.any { it.action == DeviceAuditActions.DEVICE_DELETED && it.entityId == rejected.id })
        assertEquals(1, env.tenantRepo.tenants.size)
        assertEquals(1, env.subRepo.subs.size)

        // 5. QR Request baru dengan device_id yang sama -> mendaftar bersih sebagai PENDING baru & dapat diotorisasi + diterbitkan lisensi.
        val reqId3 = "33333333-4444-4555-8666-777777777777"
        val challenge3 = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { i -> (i + 31).toByte() })
        val freshWire = posWire(requestId = reqId3, challengeId = challenge3, currentSequence = 0L)

        val freshBind = (env.bindUseCase(BindPosTenantAndDeviceRequest(freshWire)) as DomainResult.Success).value
        assertEquals(DeviceStatus.PENDING, freshBind.device.status)
        assertEquals(deviceId1, freshBind.device.deviceId)
        assertNotEquals(rejected.id, freshBind.device.id)
        assertTrue(freshBind.canAuthorizeDevice)

        val authorized = (env.authorizeUseCase(freshBind.device.id, "Otorisasi pendaftaran ulang valid", validProof()) as DomainResult.Success).value
        assertEquals(DeviceStatus.ACTIVE, authorized.status)

        val issued = (env.issueUseCase(freshWire, validProof()) as DomainResult.Success).value
        assertEquals(1L, issued.payload.sequenceNumber)
    }

    private inner class BindingTestEnv(
        trustedGate: PosTrustedKeyProvisioningGate = object : PosTrustedKeyProvisioningGate {
            override fun verifyTrustedForPos(signingKey: SigningKey): DomainResult<Unit> = DomainResult.Success(Unit)
        },
    ) {
        val clock = QrClock { clockNowMs }
        val parser = MultiProductQrParser(LaundryQrParser(clock), PosLegacyQrParser(clock), PosV2QrParser(clock))
        val productRepo = InMemoryProductRepo()
        val tenantRepo = InMemoryTenantRepo()
        val deviceRepo = InMemoryDeviceRepo()
        val subRepo = InMemorySubscriptionRepo()
        val planRepo = InMemoryPlanRepo()
        val licenseRepo = InMemoryLicenseRepo()
        val auditRepo = InMemoryAuditRepo()
        val secRepo = InMemorySecurityStateRepo()
        val keyRepo = InMemorySigningKeyRepo()
        val paymentRepo = InMemoryPaymentRepo()

        // TransactionRunner reentrant dengan snapshot rollback nyata di memori.
        val txRunner = object : TransactionRunner {
            private var depth = 0
            override suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T> {
                if (depth > 0) {
                    return block()
                }
                val tSnap = LinkedHashMap(tenantRepo.tenants)
                val dSnap = LinkedHashMap(deviceRepo.devices)
                val hSnap = ArrayList(deviceRepo.histories)
                val lSnap = LinkedHashMap(licenseRepo.licenses)
                val rSnap = LinkedHashMap(licenseRepo.requests)
                val aSnap = ArrayList(auditRepo.events)
                depth++
                return try {
                    val outcome = block()
                    if (outcome is DomainResult.Failure) {
                        restore(tSnap, dSnap, hSnap, lSnap, rSnap, aSnap)
                    }
                    outcome
                } catch (t: Throwable) {
                    restore(tSnap, dSnap, hSnap, lSnap, rSnap, aSnap)
                    throw t
                } finally {
                    depth--
                }
            }

            private fun restore(
                tSnap: LinkedHashMap<String, Tenant>,
                dSnap: LinkedHashMap<String, Device>,
                hSnap: ArrayList<DeviceBindingHistory>,
                lSnap: LinkedHashMap<String, LicenseRecord>,
                rSnap: LinkedHashMap<String, IssuanceRequest>,
                aSnap: ArrayList<AuditEvent>,
            ) {
                tenantRepo.tenants.clear(); tenantRepo.tenants.putAll(tSnap)
                deviceRepo.devices.clear(); deviceRepo.devices.putAll(dSnap)
                deviceRepo.histories.clear(); deviceRepo.histories.addAll(hSnap)
                licenseRepo.licenses.clear(); licenseRepo.licenses.putAll(lSnap)
                licenseRepo.requests.clear(); licenseRepo.requests.putAll(rSnap)
                auditRepo.events.clear(); auditRepo.events.addAll(aSnap)
            }
        }

        val auditService = DefaultAuditService(auditRepo, txRunner, clockEpochMs = { clockNowMs })
        val createOrResolveTenant = CreateOrResolveTenantFromProductRequestUseCase(
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            clockEpochMs = { clockNowMs },
        )
        val registerOrResolveDevice = RegisterOrResolveDeviceUseCase(
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = deviceRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            clockEpochMs = { clockNowMs },
        )
        val bindUseCase = BindPosTenantAndDeviceFromQrUseCase(
            multiProductQrParser = parser,
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = deviceRepo,
            subscriptionRepository = subRepo,
            planRepository = planRepo,
            licenseRepository = licenseRepo,
            createOrResolveTenantUseCase = createOrResolveTenant,
            registerOrResolveDeviceUseCase = registerOrResolveDevice,
            auditService = auditService,
            transactionRunner = txRunner,
            qrClock = clock,
        )
        val authorizeUseCase = AuthorizeDeviceUseCase(
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = deviceRepo,
            subscriptionRepository = subRepo,
            planRepository = planRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            clockEpochMs = { clockNowMs },
        )
        val rejectUseCase = RejectDeviceUseCase(
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = deviceRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            clockEpochMs = { clockNowMs },
        )
        val deleteRejectedUseCase = DeleteRejectedDeviceUseCase(
            deviceRepository = deviceRepo,
            licenseRepository = licenseRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            clockEpochMs = { clockNowMs },
        )

        private val kp: KeyPair = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        val signingService = FakeSigningService(kp)
        val issueUseCase = IssuePosQrResponseUseCase(
            multiProductQrParser = parser,
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = deviceRepo,
            subscriptionRepository = subRepo,
            planRepository = planRepo,
            licenseRepository = licenseRepo,
            signingKeyRepository = keyRepo,
            adminSecurityStateRepository = secRepo,
            signingService = signingService,
            posTrustedKeyProvisioningGate = trustedGate,
            auditService = auditService,
            transactionRunner = txRunner,
            qrClock = clock,
            reauthClockEpochMs = { clockNowMs },
            paymentRepository = paymentRepo,
        )

        fun seedPosProductEnabled() {
            productRepo.products[PlatformProductIds.POS_PARFUM] = Product(
                id = "prod-pos",
                productId = PlatformProductIds.POS_PARFUM,
                name = "POS Parfum Refill",
                applicationId = "com.sumberbarokah.posparfumrefill",
                androidNamespace = "com.sumberbarokah.posparfumrefill",
                currentContractVersion = "v1",
                status = ProductStatus.ACTIVE,
                adapterKey = "pos_parfum",
                integrationStatus = IntegrationStatus.ENABLED,
                metadataJson = "{}",
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            productRepo.products[PlatformProductIds.LAUNDRY_MANAGEMENT] = Product(
                id = "prod-laundry",
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                name = "Zamira Wash",
                applicationId = "com.sumberbarokah.laundry",
                androidNamespace = "com.sumberbarokah.laundry",
                currentContractVersion = "v1",
                status = ProductStatus.ACTIVE,
                adapterKey = "laundry_management",
                integrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
                metadataJson = "{}",
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
        }

        fun seedTenantAndPlan(maxDevices: Int) {
            tenantRepo.tenants["cbid-seeded"] = Tenant(
                id = "cbid-seeded",
                tenantId = posTenantId1,
                productId = PlatformProductIds.POS_PARFUM,
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Toko Mawar",
                ownerName = null,
                contactPhone = null,
                email = null,
                businessReference = null,
                status = TenantStatus.ACTIVE,
                notes = null,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            seedPlanAndSubOnly(maxDevices)
        }

        fun seedSecurityKeysAndSubscription(maxDevices: Int) {
            seedPlanAndSubOnly(maxDevices)
            val b64 = Base64.getEncoder().encodeToString(kp.public.encoded).chunked(64).joinToString("\n")
            val pem = "-----BEGIN PUBLIC KEY-----\n$b64\n-----END PUBLIC KEY-----"
            val key = SigningKey(
                id = "k-1",
                keyId = "adm-pos-1",
                keyRole = SigningKeyRole.ADMIN_SIGNING,
                algorithm = "ECDSA_P256",
                publicKeyPem = pem,
                publicKeyFingerprint = MessageDigest.getInstance("SHA-256").digest(kp.public.encoded).joinToString("") { "%02x".format(it) },
                keystoreAlias = "alias-1",
                status = SigningKeyStatus.ACTIVE,
                validFrom = issuedAtMs,
                validUntil = null,
                rootCertificate = null,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            keyRepo.keys[key.keyId] = key
            secRepo.state = AdminSecurityState(
                pinVerifier = "v",
                pinSalt = "s",
                failedAttempts = 0,
                lockoutUntil = null,
                activeSigningKeyId = key.keyId,
                administratorDeviceStatus = AdministratorDeviceStatus.ACTIVE,
                lastSecurityCheckAt = issuedAtMs,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
        }

        private fun seedPlanAndSubOnly(maxDevices: Int) {
            val plan = Plan(
                id = "plan-1",
                planId = "POS_PRO",
                productId = PlatformProductIds.POS_PARFUM,
                name = "POS Pro",
                priceAmount = 150_000L,
                currency = "IDR",
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION,
                status = PlanStatus.ACTIVE,
                graceDays = 7,
                maxDevices = maxDevices,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            planRepo.plans[plan.id] = plan
            planRepo.entitlements[plan.id] = listOf(PlanEntitlement("e-1", plan.id, "pos.sales", "true", issuedAtMs))
            subRepo.subs["sub-1"] = Subscription(
                id = "sub-1",
                subscriptionId = "SUB-1",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId1,
                planIdRef = plan.id,
                status = SubscriptionStatus.ACTIVE,
                startedAt = issuedAtMs,
                validUntil = issuedAtMs + 86_400_000L * 30L,
                graceUntil = issuedAtMs + 86_400_000L * 37L,
                autoRenew = false,
                source = SubscriptionSource.MANUAL_PAYMENT,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            paymentRepo.payments["pay-1"] = Payment(
                id = "pay-1",
                paymentId = "PAY-1",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId1,
                amount = 150_000L,
                method = PaymentMethod.BANK_TRANSFER,
                referenceNumber = "TRF-1",
                proofUri = "content://proof/1",
                paidAt = issuedAtMs,
                status = PaymentStatus.VERIFIED,
                verifiedAt = issuedAtMs,
                verificationNote = "Terverifikasi",
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            paymentRepo.allocations += PaymentAllocation(
                id = "alloc-1",
                paymentIdRef = "pay-1",
                targetType = PaymentAllocationTargetType.SUBSCRIPTION,
                targetId = "sub-1",
                allocatedAmount = 150_000L,
                createdAt = issuedAtMs,
            )
        }
    }

    private class FakeSigningService(private val kp: KeyPair) : SigningService {
        override fun getActiveKeyMetadata(): DomainResult<PublicKeyExport?> = DomainResult.Success(null)
        override fun generateAdminSigningKey(keyId: String): DomainResult<KeyCreationResult> = error("unused")
        override fun exportPublicKey(keyId: String, keystoreAlias: String): DomainResult<PublicKeyExport> = error("unused")
        override fun isKeyAvailable(keystoreAlias: String): Boolean = true
        override fun sign(keyId: String, keystoreAlias: String, canonicalPayload: ByteArray): DomainResult<SigningPayloadResult> =
            DomainResult.Failure(DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "pending"))
        override fun signPosCanonicalResponse(keyId: String, keystoreAlias: String, canonicalPayload: ByteArray): DomainResult<SigningPayloadResult> {
            val sig = Signature.getInstance("SHA256withECDSA").apply {
                initSign(kp.private)
                update(canonicalPayload)
            }.sign()
            return DomainResult.Success(
                SigningPayloadResult(
                    keyId = keyId,
                    signatureBase64 = Base64.getUrlEncoder().withoutPadding().encodeToString(sig),
                    algorithm = "ECDSA_P256",
                    digestAlgorithm = "SHA256withECDSA",
                ),
            )
        }
        override fun verifyRootAuthorization(authorizationEnvelope: RootAuthorizationEnvelope): DomainResult<RootAuthorizationVerification> = error("unused")
        override fun activateNewAdministratorKey(authorizationEnvelope: RootAuthorizationEnvelope): DomainResult<PublicKeyExport> = error("unused")
        override fun deleteUncommittedKey(keystoreAlias: String): DomainResult<Unit> = DomainResult.Success(Unit)
    }

    private class InMemoryProductRepo : ProductRepository {
        val products = linkedMapOf<String, Product>()
        override suspend fun create(product: Product) = DomainResult.Success(Unit).also { products[product.productId] = product }
        override suspend fun insertIgnore(product: Product) = DomainResult.Success(products.putIfAbsent(product.productId, product) == null)
        override suspend fun update(product: Product) = DomainResult.Success(Unit).also { products[product.productId] = product }
        override suspend fun deleteById(id: String) = DomainResult.Success(false)
        override suspend fun getById(id: String) = DomainResult.Success(products.values.firstOrNull { it.id == id })
        override suspend fun getByProductId(productId: String) = DomainResult.Success(products[productId])
        override fun observeByProductId(productId: String) = flowOf(products[productId])
        override fun observeAll() = flowOf(products.values.toList())
        override suspend fun count() = DomainResult.Success(products.size)
        override suspend fun getRelatedCounts(productId: String) = DomainResult.Success(ProductRelatedCounts(0, 0, 0, 0))
    }

    private class InMemoryTenantRepo : TenantRepository {
        val tenants = linkedMapOf<String, Tenant>()
        override suspend fun create(tenant: Tenant) = DomainResult.Success(Unit).also { tenants[tenant.id] = tenant }
        override suspend fun insertIgnore(tenant: Tenant): DomainResult<Boolean> {
            val dup = tenants.values.any { it.tenantId == tenant.tenantId }
            if (!dup) tenants[tenant.id] = tenant
            return DomainResult.Success(!dup)
        }
        override suspend fun update(tenant: Tenant) = DomainResult.Success(Unit).also { tenants[tenant.id] = tenant }
        override suspend fun getById(id: String) = DomainResult.Success(tenants[id])
        override suspend fun getByTenantId(tenantId: String) = DomainResult.Success(tenants.values.firstOrNull { it.tenantId == tenantId })
        override suspend fun getByProductAndTenantId(productId: String, tenantId: String) =
            DomainResult.Success(tenants.values.firstOrNull { it.productId == productId && it.tenantId == tenantId })
        override fun observeById(id: String) = flowOf(tenants[id])
        override fun observeAll() = flowOf(tenants.values.toList())
        override suspend fun count() = DomainResult.Success(tenants.size)
        override suspend fun getRelatedCounts(tenantId: String) = DomainResult.Success(TenantRelatedCounts(0, 0, 0, 0, 0))
    }

    private class InMemoryDeviceRepo : DeviceRepository {
        val devices = linkedMapOf<String, Device>()
        val histories = mutableListOf<DeviceBindingHistory>()
        var failNextInsert = false

        override suspend fun create(device: Device) = DomainResult.Success(Unit).also { devices[device.id] = device }
        override suspend fun insertIgnore(device: Device): DomainResult<Boolean> {
            if (failNextInsert) {
                failNextInsert = false
                return DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "Simulasi gagal insert device."))
            }
            val dup = devices.values.any {
                it.productId == device.productId && it.tenantId == device.tenantId && it.deviceId == device.deviceId
            }
            if (!dup) devices[device.id] = device
            return DomainResult.Success(!dup)
        }
        override suspend fun update(device: Device) = DomainResult.Success(Unit).also { devices[device.id] = device }
        override suspend fun getById(id: String) = DomainResult.Success(devices[id])
        override suspend fun getByBindingTuple(productId: String, tenantId: String, deviceId: String) =
            DomainResult.Success(devices.values.firstOrNull { it.productId == productId && it.tenantId == tenantId && it.deviceId == deviceId })
        override suspend fun getAllByDeviceId(deviceId: String) =
            DomainResult.Success(devices.values.filter { it.deviceId == deviceId })
        override suspend fun getByTenant(productId: String, tenantId: String) =
            DomainResult.Success(devices.values.filter { it.productId == productId && it.tenantId == tenantId })
        override suspend fun countActiveByBinding(productId: String, tenantId: String) =
            DomainResult.Success(devices.values.count { it.productId == productId && it.tenantId == tenantId && it.status == DeviceStatus.ACTIVE })
        override fun observeById(id: String) = flowOf(devices[id])
        override fun observeAll() = flowOf(devices.values.toList())
        override suspend fun count() = DomainResult.Success(devices.size)
        override suspend fun recordBindingHistory(history: DeviceBindingHistory) = DomainResult.Success(Unit).also { histories += history }
        override suspend fun getBindingHistoryById(id: String) = DomainResult.Success(histories.firstOrNull { it.id == id })
        override suspend fun getBindingHistoryForDevice(deviceIdRef: String) =
            DomainResult.Success(histories.filter { it.deviceIdRef == deviceIdRef })
        override fun observeBindingHistoryForDevice(deviceIdRef: String) = flowOf(histories.toList())
        override fun observeAllBindingHistory() = flowOf(histories.toList())
        override suspend fun countBindingHistory() = DomainResult.Success(histories.size)
        override suspend fun countIncomingBindingHistoryReferences(deviceIdRef: String) =
            DomainResult.Success(histories.count { it.relatedDeviceIdRef == deviceIdRef && it.deviceIdRef != deviceIdRef })
        override suspend fun deleteOwnBindingHistory(deviceIdRef: String) =
            DomainResult.Success(histories.count { it.deviceIdRef == deviceIdRef }.also { histories.removeAll { h -> h.deviceIdRef == deviceIdRef } })
        override suspend fun deleteById(id: String) =
            if (devices.remove(id) != null) DomainResult.Success(Unit) else DomainResult.Failure(DomainError(DomainErrorCode.NOT_FOUND, "missing"))
    }

    private class InMemorySubscriptionRepo : SubscriptionRepository {
        val subs = linkedMapOf<String, Subscription>()
        override suspend fun create(subscription: Subscription) = DomainResult.Success(Unit).also { subs[subscription.id] = subscription }
        override suspend fun getBySubscriptionId(subscriptionId: String) =
            DomainResult.Success(subs.values.firstOrNull { it.subscriptionId == subscriptionId })
        override suspend fun getByProductAndTenant(productId: String, tenantId: String) =
            DomainResult.Success(subs.values.filter { it.productId == productId && it.tenantId == tenantId })
        override fun observeAll() = flowOf(subs.values.toList())
        override suspend fun count() = DomainResult.Success(subs.size)
    }

    private class InMemoryPlanRepo : PlanRepository {
        val plans = linkedMapOf<String, Plan>()
        val entitlements = linkedMapOf<String, List<PlanEntitlement>>()
        override suspend fun createPlan(plan: Plan) = DomainResult.Success(Unit).also { plans[plan.id] = plan }
        override suspend fun getById(id: String) = DomainResult.Success(plans[id])
        override suspend fun getByPlanId(planId: String) = DomainResult.Success(plans.values.firstOrNull { it.planId == planId })
        override fun observeAllPlans() = flowOf(plans.values.toList())
        override suspend fun countPlans() = DomainResult.Success(plans.size)
        override suspend fun addEntitlement(entitlement: PlanEntitlement) = DomainResult.Success(Unit)
        override suspend fun getEntitlementById(id: String) = DomainResult.Success(null)
        override suspend fun getEntitlementsByPlan(planIdRef: String) = DomainResult.Success(entitlements[planIdRef].orEmpty())
        override fun observeEntitlementsByPlan(planIdRef: String) = flowOf(entitlements[planIdRef].orEmpty())
        override suspend fun countEntitlements() = DomainResult.Success(entitlements.values.sumOf { it.size })
    }

    private class InMemoryLicenseRepo : LicenseRepository {
        val licenses = linkedMapOf<String, LicenseRecord>()
        val requests = linkedMapOf<String, IssuanceRequest>()
        override suspend fun recordLicense(license: LicenseRecord) = DomainResult.Success(Unit).also { licenses[license.id] = license }
        override suspend fun getLicenseById(id: String) = DomainResult.Success(licenses[id])
        override suspend fun getByLicenseId(licenseId: String) = DomainResult.Success(licenses.values.firstOrNull { it.licenseId == licenseId })
        override suspend fun getMaxSequenceForBinding(productId: String, tenantId: String, deviceIdRef: String) =
            DomainResult.Success(licenses.values.filter { it.productId == productId && it.tenantId == tenantId && it.deviceIdRef == deviceIdRef }.maxOfOrNull { it.licenseSequence } ?: 0L)
        override fun observeAllLicenses() = flowOf(licenses.values.toList())
        override suspend fun countLicenses() = DomainResult.Success(licenses.size)
        override suspend fun countLicensesForDevice(deviceIdRef: String) =
            DomainResult.Success(licenses.values.count { it.deviceIdRef == deviceIdRef })
        override suspend fun recordIssuanceRequest(request: IssuanceRequest) = DomainResult.Success(Unit).also { requests["${request.productId}|${request.requestId}"] = request }
        override suspend fun getIssuanceRequest(productId: String, requestId: String) = DomainResult.Success(requests["$productId|$requestId"])
        override fun observeAllIssuanceRequests() = flowOf(requests.values.toList())
        override suspend fun countIssuanceRequests() = DomainResult.Success(requests.size)
    }

    private class InMemoryAuditRepo : AuditRepository {
        val events = mutableListOf<AuditEvent>()
        override suspend fun append(event: AuditEvent) = DomainResult.Success(Unit).also { events += event }
        override suspend fun getByEventId(eventId: String) = DomainResult.Success(events.firstOrNull { it.eventId == eventId })
        override suspend fun getLatestEvent() = DomainResult.Success(events.lastOrNull())
        override suspend fun query(filter: AuditQueryFilter) = DomainResult.Success(AuditQueryPage(events.toList(), events.size, filter.page, filter.pageSize))
        override fun observeAll() = flowOf(events.toList())
        override suspend fun count() = DomainResult.Success(events.size)
    }

    private class InMemorySecurityStateRepo : AdminSecurityStateRepository {
        var state: AdminSecurityState? = null
        override suspend fun initialize(state: AdminSecurityState) = DomainResult.Success(Unit).also { this.state = state }
        override suspend fun update(state: AdminSecurityState) = DomainResult.Success(Unit).also { this.state = state }
        override suspend fun getSingleton() = DomainResult.Success(state)
        override fun observeSingleton(): Flow<AdminSecurityState?> = MutableStateFlow(state)
        override suspend fun count() = DomainResult.Success(if (state == null) 0 else 1)
    }

    private class InMemorySigningKeyRepo : SigningKeyRepository {
        val keys = linkedMapOf<String, SigningKey>()
        override suspend fun saveMetadata(signingKey: SigningKey) = DomainResult.Success(Unit).also { keys[signingKey.keyId] = signingKey }
        override suspend fun updateMetadata(signingKey: SigningKey) = DomainResult.Success(Unit).also { keys[signingKey.keyId] = signingKey }
        override suspend fun getByKeyId(keyId: String) = DomainResult.Success(keys[keyId])
        override suspend fun getByStatus(status: SigningKeyStatus) = DomainResult.Success(keys.values.filter { it.status == status })
        override fun observeAll() = flowOf(keys.values.toList())
        override suspend fun count() = DomainResult.Success(keys.size)
    }

    private class InMemoryPaymentRepo : PaymentRepository {
        val payments = linkedMapOf<String, Payment>()
        val allocations = mutableListOf<PaymentAllocation>()
        override suspend fun recordPayment(payment: Payment) = DomainResult.Success(Unit)
        override suspend fun getById(id: String) = DomainResult.Success(payments[id])
        override suspend fun getByPaymentId(paymentId: String) =
            DomainResult.Success(payments.values.firstOrNull { it.paymentId == paymentId })
        override fun observeAllPayments() = flowOf(payments.values.toList())
        override suspend fun countPayments() = DomainResult.Success(payments.size)
        override suspend fun createAllocation(allocation: PaymentAllocation) = DomainResult.Success(Unit)
        override suspend fun getAllocationById(id: String) = DomainResult.Success(allocations.firstOrNull { it.id == id })
        override fun observeAllocationsByPayment(paymentIdRef: String) =
            flowOf(allocations.filter { it.paymentIdRef == paymentIdRef })
        override suspend fun getAllocationsByPayment(paymentIdRef: String) =
            DomainResult.Success(allocations.filter { it.paymentIdRef == paymentIdRef })
        override suspend fun getAllocationsByTarget(targetType: PaymentAllocationTargetType, targetId: String) =
            DomainResult.Success(allocations.filter { it.targetType == targetType && it.targetId == targetId })
        override suspend fun countAllocations() = DomainResult.Success(allocations.size)
    }
}
