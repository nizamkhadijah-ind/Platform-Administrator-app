package com.sumberbarokah.adminapp.core.database

import androidx.room.TypeConverter
import com.sumberbarokah.adminapp.data.local.entity.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.data.local.entity.AuditActorType
import com.sumberbarokah.adminapp.data.local.entity.AuditOutcome
import com.sumberbarokah.adminapp.data.local.entity.BackupStatus
import com.sumberbarokah.adminapp.data.local.entity.CreditEvidenceStatus
import com.sumberbarokah.adminapp.data.local.entity.CreditLedgerEntryType
import com.sumberbarokah.adminapp.data.local.entity.CreditLotStatus
import com.sumberbarokah.adminapp.data.local.entity.CustomerModel
import com.sumberbarokah.adminapp.data.local.entity.DeviceBindingAction
import com.sumberbarokah.adminapp.data.local.entity.DeviceStatus
import com.sumberbarokah.adminapp.data.local.entity.IntegrationStatus
import com.sumberbarokah.adminapp.data.local.entity.IssuanceRequestStatus
import com.sumberbarokah.adminapp.data.local.entity.LicenseStatus
import com.sumberbarokah.adminapp.data.local.entity.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.data.local.entity.PaymentMethod
import com.sumberbarokah.adminapp.data.local.entity.PaymentStatus
import com.sumberbarokah.adminapp.data.local.entity.PlanStatus
import com.sumberbarokah.adminapp.data.local.entity.PlanType
import com.sumberbarokah.adminapp.data.local.entity.ProductStatus
import com.sumberbarokah.adminapp.data.local.entity.SigningKeyRole
import com.sumberbarokah.adminapp.data.local.entity.SigningKeyStatus
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionSource
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionStatus
import com.sumberbarokah.adminapp.data.local.entity.TenantStatus

class DatabaseTypeConverters {

    private inline fun <reified T : Enum<T>> parseEnum(value: String): T =
        enumValues<T>().firstOrNull { it.name == value }
            ?: throw IllegalArgumentException("Unknown ${T::class.simpleName} value: '$value'")

    @TypeConverter
    fun fromIntegrationStatus(value: IntegrationStatus): String = value.name

    @TypeConverter
    fun toIntegrationStatus(value: String): IntegrationStatus = parseEnum(value)

    @TypeConverter
    fun fromProductStatus(value: ProductStatus): String = value.name

    @TypeConverter
    fun toProductStatus(value: String): ProductStatus = parseEnum(value)

    @TypeConverter
    fun fromCustomerModel(value: CustomerModel): String = value.name

    @TypeConverter
    fun toCustomerModel(value: String): CustomerModel = parseEnum(value)

    @TypeConverter
    fun fromTenantStatus(value: TenantStatus): String = value.name

    @TypeConverter
    fun toTenantStatus(value: String): TenantStatus = parseEnum(value)

    @TypeConverter
    fun fromDeviceStatus(value: DeviceStatus?): String? = value?.name

    @TypeConverter
    fun toDeviceStatus(value: String?): DeviceStatus? = value?.let { parseEnum<DeviceStatus>(it) }

    @TypeConverter
    fun fromDeviceBindingAction(value: DeviceBindingAction): String = value.name

    @TypeConverter
    fun toDeviceBindingAction(value: String): DeviceBindingAction = parseEnum(value)

    @TypeConverter
    fun fromPlanType(value: PlanType): String = value.name

    @TypeConverter
    fun toPlanType(value: String): PlanType = parseEnum(value)

    @TypeConverter
    fun fromPlanStatus(value: PlanStatus): String = value.name

    @TypeConverter
    fun toPlanStatus(value: String): PlanStatus = parseEnum(value)

    @TypeConverter
    fun fromSubscriptionStatus(value: SubscriptionStatus): String = value.name

    @TypeConverter
    fun toSubscriptionStatus(value: String): SubscriptionStatus = parseEnum(value)

    @TypeConverter
    fun fromSubscriptionSource(value: SubscriptionSource): String = value.name

    @TypeConverter
    fun toSubscriptionSource(value: String): SubscriptionSource = parseEnum(value)

    @TypeConverter
    fun fromPaymentMethod(value: PaymentMethod): String = value.name

    @TypeConverter
    fun toPaymentMethod(value: String): PaymentMethod = parseEnum(value)

    @TypeConverter
    fun fromPaymentStatus(value: PaymentStatus): String = value.name

    @TypeConverter
    fun toPaymentStatus(value: String): PaymentStatus = parseEnum(value)

    @TypeConverter
    fun fromPaymentAllocationTargetType(value: PaymentAllocationTargetType): String = value.name

    @TypeConverter
    fun toPaymentAllocationTargetType(value: String): PaymentAllocationTargetType = parseEnum(value)

    @TypeConverter
    fun fromLicenseStatus(value: LicenseStatus): String = value.name

    @TypeConverter
    fun toLicenseStatus(value: String): LicenseStatus = parseEnum(value)

    @TypeConverter
    fun fromIssuanceRequestStatus(value: IssuanceRequestStatus): String = value.name

    @TypeConverter
    fun toIssuanceRequestStatus(value: String): IssuanceRequestStatus = parseEnum(value)

    @TypeConverter
    fun fromSigningKeyRole(value: SigningKeyRole): String = value.name

    @TypeConverter
    fun toSigningKeyRole(value: String): SigningKeyRole = parseEnum(value)

    @TypeConverter
    fun fromSigningKeyStatus(value: SigningKeyStatus): String = value.name

    @TypeConverter
    fun toSigningKeyStatus(value: String): SigningKeyStatus = parseEnum(value)

    @TypeConverter
    fun fromCreditLotStatus(value: CreditLotStatus): String = value.name

    @TypeConverter
    fun toCreditLotStatus(value: String): CreditLotStatus = parseEnum(value)

    @TypeConverter
    fun fromCreditLedgerEntryType(value: CreditLedgerEntryType): String = value.name

    @TypeConverter
    fun toCreditLedgerEntryType(value: String): CreditLedgerEntryType = parseEnum(value)

    @TypeConverter
    fun fromCreditEvidenceStatus(value: CreditEvidenceStatus): String = value.name

    @TypeConverter
    fun toCreditEvidenceStatus(value: String): CreditEvidenceStatus = parseEnum(value)

    @TypeConverter
    fun fromAuditActorType(value: AuditActorType): String = value.name

    @TypeConverter
    fun toAuditActorType(value: String): AuditActorType = parseEnum(value)

    @TypeConverter
    fun fromAuditOutcome(value: AuditOutcome): String = value.name

    @TypeConverter
    fun toAuditOutcome(value: String): AuditOutcome = parseEnum(value)

    @TypeConverter
    fun fromBackupStatus(value: BackupStatus): String = value.name

    @TypeConverter
    fun toBackupStatus(value: String): BackupStatus = parseEnum(value)

    @TypeConverter
    fun fromAdministratorDeviceStatus(value: AdministratorDeviceStatus): String = value.name

    @TypeConverter
    fun toAdministratorDeviceStatus(value: String): AdministratorDeviceStatus = parseEnum(value)
}
