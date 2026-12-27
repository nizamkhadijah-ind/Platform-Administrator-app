package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.LicenseStatus
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocation
import com.sumberbarokah.adminapp.domain.model.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.domain.model.PaymentMethod
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanStatus
import com.sumberbarokah.adminapp.domain.model.PlanType
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.SubscriptionSource
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.usecase.common.DeviceValidator
import com.sumberbarokah.adminapp.domain.usecase.common.ProductValidator
import com.sumberbarokah.adminapp.domain.usecase.common.RelationValidator
import com.sumberbarokah.adminapp.domain.usecase.common.TenantValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainValidationUnitTest {

    private val posProduct = Product(
        id = "p-pos",
        productId = PlatformProductIds.POS_PARFUM,
        name = "POS Parfum Refill",
        applicationId = "com.sumberbarokah.parfummatrix",
        androidNamespace = "com.sumberbarokah.posparfumrefill",
        currentContractVersion = "1.0",
        adapterKey = "pos_parfum",
        integrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
        status = ProductStatus.ACTIVE,
        createdAt = 1_000L,
        updatedAt = 1_000L,
    )

    private val laundryProduct = Product(
        id = "p-laundry",
        productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
        name = "Laundry Management / Zamira Wash",
        applicationId = "com.sumberbarokah.zamira",
        androidNamespace = "com.nizamkhadijah.laundrymanagement",
        currentContractVersion = "PENDING_CONTRACT",
        adapterKey = "laundry_management",
        integrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
        status = ProductStatus.ACTIVE,
        createdAt = 1_000L,
        updatedAt = 1_000L,
    )

    @Test
    fun productValidator_acceptsValidProductsAndRejectsLaundryEnabledOrInvalidId() {
        assertTrue(ProductValidator.validateForCreate(posProduct).isSuccess)
        assertTrue(ProductValidator.validateForCreate(laundryProduct).isSuccess)

        val badId = posProduct.copy(productId = "pos-parfum")
        assertEquals(DomainErrorCode.VALIDATION_ERROR, ProductValidator.validateForCreate(badId).errorOrNull()?.code)

        val laundryEnabled = laundryProduct.copy(integrationStatus = IntegrationStatus.ENABLED)
        assertEquals(
            DomainErrorCode.ADAPTER_UNAVAILABLE,
            ProductValidator.validateForCreate(laundryEnabled).errorOrNull()?.code,
        )

        val immutableFailure = ProductValidator.validateProductIdChange(
            currentProductId = PlatformProductIds.POS_PARFUM,
            requestedProductId = "POS_OTHER",
            hasRelatedHistory = true,
        )
        assertEquals(DomainErrorCode.CONFLICT, immutableFailure.errorOrNull()?.code)

        val inactiveProduct = posProduct.copy(status = ProductStatus.INACTIVE)
        assertEquals(
            DomainErrorCode.PRODUCT_DISABLED,
            ProductValidator.validateUsableForQrIssuance(inactiveProduct).errorOrNull()?.code,
        )
        assertEquals(
            DomainErrorCode.ADAPTER_UNAVAILABLE,
            ProductValidator.validateUsableForQrIssuance(laundryProduct).errorOrNull()?.code,
        )
    }

    @Test
    fun tenantValidator_enforcesCustomerModelsPerProduct() {
        val posStandard = sampleTenant(PlatformProductIds.POS_PARFUM, CustomerModel.STANDARD_SUBSCRIPTION)
        val laundryStandard = sampleTenant(PlatformProductIds.LAUNDRY_MANAGEMENT, CustomerModel.STANDARD_SUBSCRIPTION)
        val laundryPartner = sampleTenant(PlatformProductIds.LAUNDRY_MANAGEMENT, CustomerModel.PERFUME_PARTNER_CREDIT)

        assertTrue(TenantValidator.validateForCreate(posStandard, posProduct).isSuccess)
        assertTrue(TenantValidator.validateForCreate(laundryStandard, laundryProduct).isSuccess)
        assertTrue(TenantValidator.validateForCreate(laundryPartner, laundryProduct).isSuccess)

        val posCredit = sampleTenant(PlatformProductIds.POS_PARFUM, CustomerModel.PERFUME_PARTNER_CREDIT)
        assertEquals(
            DomainErrorCode.VALIDATION_ERROR,
            TenantValidator.validateForCreate(posCredit, posProduct).errorOrNull()?.code,
        )

        val laundryNotApplicable = sampleTenant(PlatformProductIds.LAUNDRY_MANAGEMENT, CustomerModel.NOT_APPLICABLE)
        assertEquals(
            DomainErrorCode.VALIDATION_ERROR,
            TenantValidator.validateForCreate(laundryNotApplicable, laundryProduct).errorOrNull()?.code,
        )

        val productMismatch = sampleTenant(PlatformProductIds.POS_PARFUM, CustomerModel.STANDARD_SUBSCRIPTION)
        assertEquals(
            DomainErrorCode.BINDING_MISMATCH,
            TenantValidator.validateForCreate(productMismatch, laundryProduct).errorOrNull()?.code,
        )

        assertEquals(
            DomainErrorCode.PRODUCT_DISABLED,
            TenantValidator.validateForCreate(posStandard, posProduct.copy(status = ProductStatus.INACTIVE)).errorOrNull()?.code,
        )

        assertEquals(
            DomainErrorCode.CONFLICT,
            TenantValidator.validateCustomerModelChange(
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                currentModel = CustomerModel.STANDARD_SUBSCRIPTION,
                newModel = CustomerModel.PERFUME_PARTNER_CREDIT,
                hasLifecycleHistory = true,
            ).errorOrNull()?.code,
        )
    }

    @Test
    fun deviceValidator_acceptsValidBindingAndRejectsMismatchOrRevokedOrHardwareId() {
        val tenant = sampleTenant(PlatformProductIds.POS_PARFUM, CustomerModel.STANDARD_SUBSCRIPTION)
        val validDevice = sampleDevice(productId = tenant.productId, tenantId = tenant.tenantId)
        assertTrue(DeviceValidator.validateForCreate(validDevice, posProduct, tenant).isSuccess)
        assertTrue(DeviceValidator.validateEligibleForAuthorization(validDevice).isSuccess)

        val wrongProduct = validDevice.copy(productId = PlatformProductIds.LAUNDRY_MANAGEMENT)
        assertEquals(
            DomainErrorCode.BINDING_MISMATCH,
            DeviceValidator.validateForCreate(wrongProduct, posProduct, tenant).errorOrNull()?.code,
        )

        val wrongTenant = validDevice.copy(tenantId = "OTHER_TENANT")
        assertEquals(
            DomainErrorCode.BINDING_MISMATCH,
            DeviceValidator.validateForCreate(wrongTenant, posProduct, tenant).errorOrNull()?.code,
        )

        val imeiDevice = validDevice.copy(deviceId = "imei:123456789012345")
        assertEquals(
            DomainErrorCode.VALIDATION_ERROR,
            DeviceValidator.validateForCreate(imeiDevice, posProduct, tenant).errorOrNull()?.code,
        )

        val revokedDevice = validDevice.copy(status = DeviceStatus.REVOKED)
        assertEquals(
            DomainErrorCode.DEVICE_NOT_AUTHORIZED,
            DeviceValidator.validateEligibleForAuthorization(revokedDevice).errorOrNull()?.code,
        )
    }

    @Test
    fun relationValidator_separatesSubscriptionFromPartnerCreditAndChecksPaymentsAndLicense() {
        val laundryStandard = sampleTenant(PlatformProductIds.LAUNDRY_MANAGEMENT, CustomerModel.STANDARD_SUBSCRIPTION, "t-std")
        val laundryPartner = sampleTenant(PlatformProductIds.LAUNDRY_MANAGEMENT, CustomerModel.PERFUME_PARTNER_CREDIT, "t-crd")
        val laundryPlan = Plan(
            id = "plan-1",
            planId = "LAUNDRY_BASIC",
            productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
            name = "Laundry Basic",
            priceAmount = 150_000L,
            currency = "IDR",
            durationDays = 30,
            planType = PlanType.SUBSCRIPTION,
            status = PlanStatus.ACTIVE,
            graceDays = 7,
            maxDevices = 1,
            createdAt = 1_000L,
            updatedAt = 1_000L,
        )
        assertTrue(RelationValidator.validatePlanForProduct(laundryPlan, laundryProduct).isSuccess)
        assertEquals(
            DomainErrorCode.BINDING_MISMATCH,
            RelationValidator.validatePlanForProduct(laundryPlan, posProduct).errorOrNull()?.code,
        )

        val stdSub = Subscription(
            id = "sub-1",
            subscriptionId = "SUB-001",
            productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
            tenantId = laundryStandard.tenantId,
            planIdRef = laundryPlan.id,
            status = SubscriptionStatus.ACTIVE,
            startedAt = 1_000L,
            validUntil = 2_000L,
            graceUntil = 2_500L,
            autoRenew = false,
            source = SubscriptionSource.MANUAL_PAYMENT,
            createdAt = 1_000L,
            updatedAt = 1_000L,
        )
        assertTrue(RelationValidator.validateSubscriptionBinding(stdSub, laundryProduct, laundryStandard, laundryPlan).isSuccess)

        val partnerSub = stdSub.copy(tenantId = laundryPartner.tenantId)
        assertEquals(
            DomainErrorCode.VALIDATION_ERROR,
            RelationValidator.validateSubscriptionBinding(partnerSub, laundryProduct, laundryPartner, laundryPlan).errorOrNull()?.code,
        )

        val pendingPayment = Payment(
            id = "pay-1",
            paymentId = "PAY-001",
            productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
            tenantId = laundryStandard.tenantId,
            amount = 100_000L,
            currency = "IDR",
            method = PaymentMethod.BANK_TRANSFER,
            referenceNumber = null,
            proofUri = null,
            paidAt = 1_000L,
            status = PaymentStatus.PENDING_VERIFICATION,
            verifiedAt = null,
            verificationNote = null,
            createdAt = 1_000L,
            updatedAt = 1_000L,
        )
        assertTrue(RelationValidator.validatePaymentForRecord(pendingPayment, laundryProduct, laundryStandard).isSuccess)
        assertEquals(
            DomainErrorCode.VALIDATION_ERROR,
            RelationValidator.validatePaymentForRecord(pendingPayment.copy(amount = 0L), laundryProduct, laundryStandard).errorOrNull()?.code,
        )

        val allocation = PaymentAllocation(
            id = "pa-1",
            paymentIdRef = pendingPayment.id,
            targetType = PaymentAllocationTargetType.SUBSCRIPTION,
            targetId = stdSub.id,
            allocatedAmount = 60_000L,
            createdAt = 1_000L,
        )
        assertEquals(
            DomainErrorCode.PAYMENT_NOT_VERIFIED,
            RelationValidator.validatePaymentAllocation(allocation, pendingPayment, 0L).errorOrNull()?.code,
        )

        val verifiedPayment = pendingPayment.copy(status = PaymentStatus.VERIFIED, verifiedAt = 1_500L)
        assertTrue(RelationValidator.validatePaymentAllocation(allocation, verifiedPayment, 40_000L).isSuccess)
        assertEquals(
            DomainErrorCode.VALIDATION_ERROR,
            RelationValidator.validatePaymentAllocation(allocation, verifiedPayment, 40_001L).errorOrNull()?.code,
        )

        val enabledPos = posProduct.copy(integrationStatus = IntegrationStatus.ENABLED)
        val posTenant = sampleTenant(PlatformProductIds.POS_PARFUM, CustomerModel.STANDARD_SUBSCRIPTION, "t-pos")
        val posDevice = sampleDevice(id = "d-pos", productId = posTenant.productId, tenantId = posTenant.tenantId)
        val license = LicenseRecord(
            id = "lic-1",
            licenseId = "LIC-001",
            productId = PlatformProductIds.POS_PARFUM,
            tenantId = posTenant.tenantId,
            deviceIdRef = posDevice.id,
            subscriptionIdRef = null,
            planIdRef = null,
            licenseSequence = 1L,
            status = LicenseStatus.ISSUED,
            issuedAt = 1_000L,
            validFrom = 1_000L,
            validUntil = 2_000L,
            entitlementSnapshotJson = "{}",
            contractVersion = "1.0",
            schemaVersion = 1,
            keyId = "KEY-1",
            payloadDigest = "digest",
            signature = "sig",
            createdAt = 1_000L,
        )
        assertTrue(RelationValidator.validateLicenseBinding(license, enabledPos, posTenant, posDevice).isSuccess)
        assertEquals(
            DomainErrorCode.ADAPTER_UNAVAILABLE,
            RelationValidator.validateLicenseBinding(license, posProduct, posTenant, posDevice).errorOrNull()?.code,
        )
        val badSeq = license.copy(licenseSequence = 0L)
        assertTrue(RelationValidator.validateLicenseBinding(badSeq, enabledPos, posTenant, posDevice) is DomainResult.Failure)
    }

    private fun sampleTenant(
        productId: String,
        customerModel: CustomerModel,
        tenantId: String = "TENANT-01",
    ) = Tenant(
        id = "id-$tenantId",
        tenantId = tenantId,
        productId = productId,
        customerModel = customerModel,
        displayName = "Tenant Uji",
        ownerName = null,
        contactPhone = null,
        email = null,
        businessReference = null,
        status = TenantStatus.ACTIVE,
        notes = null,
        createdAt = 1_000L,
        updatedAt = 1_000L,
    )

    private fun sampleDevice(
        id: String = "d-1",
        productId: String,
        tenantId: String,
    ) = Device(
        id = id,
        deviceId = "install-uuid-001",
        productId = productId,
        tenantId = tenantId,
        deviceLabel = "Kasir",
        appVersion = "1.0.0",
        contractVersion = "1.0",
        status = DeviceStatus.PENDING,
        firstSeenAt = 1_000L,
        authorizedAt = null,
        revokedAt = null,
        createdAt = 1_000L,
        updatedAt = 1_000L,
    )
}
