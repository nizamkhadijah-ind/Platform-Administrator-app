package com.sumberbarokah.adminapp.data.local.entity

enum class IntegrationStatus {
    ENABLED,
    DISABLED_PENDING_CONTRACT,
    DISABLED,
}

enum class ProductStatus {
    ACTIVE,
    INACTIVE,
}

enum class CustomerModel {
    STANDARD_SUBSCRIPTION,
    PERFUME_PARTNER_CREDIT,
    NOT_APPLICABLE,
}

enum class TenantStatus {
    ACTIVE,
    SUSPENDED,
    CLOSED,
}

enum class DeviceStatus {
    PENDING,
    ACTIVE,
    SUSPENDED,
    REVOKED,
    REJECTED,
}

enum class DeviceBindingAction {
    REGISTERED,
    AUTHORIZED,
    SUSPENDED,
    REVOKED,
    TRANSFERRED,
    REACTIVATED,
    REJECTED,
}

enum class PlanType {
    SUBSCRIPTION,
    DEMO,
    LIFETIME,
    CUSTOM,
}

enum class PlanStatus {
    ACTIVE,
    INACTIVE,
}

enum class SubscriptionStatus {
    PENDING,
    TRIAL,
    ACTIVE,
    GRACE,
    EXPIRED,
    SUSPENDED,
    CANCELLED,
}

enum class SubscriptionSource {
    MANUAL_PAYMENT,
    DEMO,
    ADMIN_ADJUSTMENT,
}

enum class PaymentMethod {
    CASH,
    BANK_TRANSFER,
    OTHER,
}

enum class PaymentStatus {
    RECORDED,
    PENDING_VERIFICATION,
    VERIFIED,
    REJECTED,
    VOIDED,
}

enum class PaymentAllocationTargetType {
    SUBSCRIPTION,
    CREDIT_LOT,
}

enum class LicenseStatus {
    ISSUED,
    ACTIVE,
    SUSPENDED,
    REVOKED,
    SUPERSEDED,
}

enum class IssuanceRequestStatus {
    RECEIVED,
    APPROVED,
    REJECTED,
    ISSUED,
    EXPIRED,
}

enum class SigningKeyRole {
    ADMIN_SIGNING,
    PRODUCT_VERIFY,
    ROOT_AUTHORITY,
}

enum class SigningKeyStatus {
    PENDING,
    ACTIVE,
    RETIRED,
    REVOKED,
}

enum class CreditLotStatus {
    ACTIVE,
    EXHAUSTED,
    EXPIRED,
    REVOKED,
}

enum class CreditLedgerEntryType {
    GRANT,
    CONSUME,
    ADJUSTMENT,
    REVERSAL,
    EXPIRE,
}

enum class CreditEvidenceStatus {
    NOT_REQUIRED,
    VERIFIED,
    PENDING,
    REJECTED,
}

enum class AuditActorType {
    ADMIN,
    SYSTEM,
}

enum class AuditOutcome {
    SUCCESS,
    FAILURE,
}

enum class BackupStatus {
    CREATED,
    EXPORTED,
    VERIFIED,
    RESTORED,
    REJECTED,
}

enum class AdministratorDeviceStatus {
    ACTIVE,
    RECOVERY_REQUIRED,
    LOCKED,
}
