package com.sumberbarokah.adminapp.data.local.mapper

import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.data.local.entity.AdministratorDeviceStatus as EntityAdministratorDeviceStatus
import com.sumberbarokah.adminapp.data.local.entity.AuditActorType as EntityAuditActorType
import com.sumberbarokah.adminapp.data.local.entity.AuditOutcome as EntityAuditOutcome
import com.sumberbarokah.adminapp.data.local.entity.BackupStatus as EntityBackupStatus
import com.sumberbarokah.adminapp.data.local.entity.CreditEvidenceStatus as EntityCreditEvidenceStatus
import com.sumberbarokah.adminapp.data.local.entity.CreditLedgerEntryType as EntityCreditLedgerEntryType
import com.sumberbarokah.adminapp.data.local.entity.CreditLotStatus as EntityCreditLotStatus
import com.sumberbarokah.adminapp.data.local.entity.CustomerModel as EntityCustomerModel
import com.sumberbarokah.adminapp.data.local.entity.DeviceBindingAction as EntityDeviceBindingAction
import com.sumberbarokah.adminapp.data.local.entity.DeviceStatus as EntityDeviceStatus
import com.sumberbarokah.adminapp.data.local.entity.IntegrationStatus as EntityIntegrationStatus
import com.sumberbarokah.adminapp.data.local.entity.IssuanceRequestStatus as EntityIssuanceRequestStatus
import com.sumberbarokah.adminapp.data.local.entity.LicenseStatus as EntityLicenseStatus
import com.sumberbarokah.adminapp.data.local.entity.PaymentAllocationTargetType as EntityPaymentAllocationTargetType
import com.sumberbarokah.adminapp.data.local.entity.PaymentMethod as EntityPaymentMethod
import com.sumberbarokah.adminapp.data.local.entity.PaymentStatus as EntityPaymentStatus
import com.sumberbarokah.adminapp.data.local.entity.PlanStatus as EntityPlanStatus
import com.sumberbarokah.adminapp.data.local.entity.PlanType as EntityPlanType
import com.sumberbarokah.adminapp.data.local.entity.ProductStatus as EntityProductStatus
import com.sumberbarokah.adminapp.data.local.entity.SigningKeyRole as EntitySigningKeyRole
import com.sumberbarokah.adminapp.data.local.entity.SigningKeyStatus as EntitySigningKeyStatus
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionSource as EntitySubscriptionSource
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionStatus as EntitySubscriptionStatus
import com.sumberbarokah.adminapp.data.local.entity.TenantStatus as EntityTenantStatus
import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.BackupStatus
import com.sumberbarokah.adminapp.domain.model.CreditEvidenceStatus
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntryType
import com.sumberbarokah.adminapp.domain.model.CreditLotStatus
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.DeviceBindingAction
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.IssuanceRequestStatus
import com.sumberbarokah.adminapp.domain.model.LicenseStatus
import com.sumberbarokah.adminapp.domain.model.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.domain.model.PaymentMethod
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.PlanStatus
import com.sumberbarokah.adminapp.domain.model.PlanType
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.model.SigningKeyRole
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.model.SubscriptionSource
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.TenantStatus

/**
 * Helper aman untuk pemetaan enum dua arah tanpa silent default.
 * Nilai enum tidak dikenal ditolak secara eksplisit (fail-closed).
 */
object EnumMapper {

    inline fun <reified T : Enum<T>> parseOrNull(rawValue: String?): T? {
        if (rawValue.isNullOrBlank()) return null
        return enumValues<T>().firstOrNull { it.name == rawValue }
    }

    inline fun <reified T : Enum<T>> parseSafely(rawValue: String?, field: String? = null): DomainResult<T> {
        val parsed = parseOrNull<T>(rawValue)
        return if (parsed != null) {
            DomainResult.Success(parsed)
        } else {
            DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Nilai ${T::class.simpleName} tidak dikenal.",
                    field = field,
                ),
            )
        }
    }

    inline fun <reified T : Enum<T>> requireByName(rawValue: String): T =
        enumValues<T>().firstOrNull { it.name == rawValue }
            ?: throw IllegalArgumentException("Unknown ${T::class.simpleName} value: '$rawValue'")
}

// IntegrationStatus
fun EntityIntegrationStatus.toDomain(): IntegrationStatus = EnumMapper.requireByName(name)
fun IntegrationStatus.toEntity(): EntityIntegrationStatus = EnumMapper.requireByName(name)

// ProductStatus
fun EntityProductStatus.toDomain(): ProductStatus = EnumMapper.requireByName(name)
fun ProductStatus.toEntity(): EntityProductStatus = EnumMapper.requireByName(name)

// CustomerModel
fun EntityCustomerModel.toDomain(): CustomerModel = EnumMapper.requireByName(name)
fun CustomerModel.toEntity(): EntityCustomerModel = EnumMapper.requireByName(name)

// TenantStatus
fun EntityTenantStatus.toDomain(): TenantStatus = EnumMapper.requireByName(name)
fun TenantStatus.toEntity(): EntityTenantStatus = EnumMapper.requireByName(name)

// DeviceStatus
fun EntityDeviceStatus.toDomain(): DeviceStatus = EnumMapper.requireByName(name)
fun DeviceStatus.toEntity(): EntityDeviceStatus = EnumMapper.requireByName(name)

// DeviceBindingAction
fun EntityDeviceBindingAction.toDomain(): DeviceBindingAction = EnumMapper.requireByName(name)
fun DeviceBindingAction.toEntity(): EntityDeviceBindingAction = EnumMapper.requireByName(name)

// PlanType
fun EntityPlanType.toDomain(): PlanType = EnumMapper.requireByName(name)
fun PlanType.toEntity(): EntityPlanType = EnumMapper.requireByName(name)

// PlanStatus
fun EntityPlanStatus.toDomain(): PlanStatus = EnumMapper.requireByName(name)
fun PlanStatus.toEntity(): EntityPlanStatus = EnumMapper.requireByName(name)

// SubscriptionStatus
fun EntitySubscriptionStatus.toDomain(): SubscriptionStatus = EnumMapper.requireByName(name)
fun SubscriptionStatus.toEntity(): EntitySubscriptionStatus = EnumMapper.requireByName(name)

// SubscriptionSource
fun EntitySubscriptionSource.toDomain(): SubscriptionSource = EnumMapper.requireByName(name)
fun SubscriptionSource.toEntity(): EntitySubscriptionSource = EnumMapper.requireByName(name)

// PaymentMethod
fun EntityPaymentMethod.toDomain(): PaymentMethod = EnumMapper.requireByName(name)
fun PaymentMethod.toEntity(): EntityPaymentMethod = EnumMapper.requireByName(name)

// PaymentStatus
fun EntityPaymentStatus.toDomain(): PaymentStatus = EnumMapper.requireByName(name)
fun PaymentStatus.toEntity(): EntityPaymentStatus = EnumMapper.requireByName(name)

// PaymentAllocationTargetType
fun EntityPaymentAllocationTargetType.toDomain(): PaymentAllocationTargetType = EnumMapper.requireByName(name)
fun PaymentAllocationTargetType.toEntity(): EntityPaymentAllocationTargetType = EnumMapper.requireByName(name)

// LicenseStatus
fun EntityLicenseStatus.toDomain(): LicenseStatus = EnumMapper.requireByName(name)
fun LicenseStatus.toEntity(): EntityLicenseStatus = EnumMapper.requireByName(name)

// IssuanceRequestStatus
fun EntityIssuanceRequestStatus.toDomain(): IssuanceRequestStatus = EnumMapper.requireByName(name)
fun IssuanceRequestStatus.toEntity(): EntityIssuanceRequestStatus = EnumMapper.requireByName(name)

// SigningKeyRole
fun EntitySigningKeyRole.toDomain(): SigningKeyRole = EnumMapper.requireByName(name)
fun SigningKeyRole.toEntity(): EntitySigningKeyRole = EnumMapper.requireByName(name)

// SigningKeyStatus
fun EntitySigningKeyStatus.toDomain(): SigningKeyStatus = EnumMapper.requireByName(name)
fun SigningKeyStatus.toEntity(): EntitySigningKeyStatus = EnumMapper.requireByName(name)

// CreditLotStatus
fun EntityCreditLotStatus.toDomain(): CreditLotStatus = EnumMapper.requireByName(name)
fun CreditLotStatus.toEntity(): EntityCreditLotStatus = EnumMapper.requireByName(name)

// CreditLedgerEntryType
fun EntityCreditLedgerEntryType.toDomain(): CreditLedgerEntryType = EnumMapper.requireByName(name)
fun CreditLedgerEntryType.toEntity(): EntityCreditLedgerEntryType = EnumMapper.requireByName(name)

// CreditEvidenceStatus
fun EntityCreditEvidenceStatus.toDomain(): CreditEvidenceStatus = EnumMapper.requireByName(name)
fun CreditEvidenceStatus.toEntity(): EntityCreditEvidenceStatus = EnumMapper.requireByName(name)

// AuditActorType
fun EntityAuditActorType.toDomain(): AuditActorType = EnumMapper.requireByName(name)
fun AuditActorType.toEntity(): EntityAuditActorType = EnumMapper.requireByName(name)

// AuditOutcome
fun EntityAuditOutcome.toDomain(): AuditOutcome = EnumMapper.requireByName(name)
fun AuditOutcome.toEntity(): EntityAuditOutcome = EnumMapper.requireByName(name)

// BackupStatus
fun EntityBackupStatus.toDomain(): BackupStatus = EnumMapper.requireByName(name)
fun BackupStatus.toEntity(): EntityBackupStatus = EnumMapper.requireByName(name)

// AdministratorDeviceStatus
fun EntityAdministratorDeviceStatus.toDomain(): AdministratorDeviceStatus = EnumMapper.requireByName(name)
fun AdministratorDeviceStatus.toEntity(): EntityAdministratorDeviceStatus = EnumMapper.requireByName(name)
