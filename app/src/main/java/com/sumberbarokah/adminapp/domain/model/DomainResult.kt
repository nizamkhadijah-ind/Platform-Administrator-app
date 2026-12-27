package com.sumberbarokah.adminapp.domain.model

/**
 * Kode error domain sesuai docs/02-ARCHITECTURE.md (§14) dan docs/05-API-CONTRACT.md (§6).
 */
enum class DomainErrorCode {
    VALIDATION_ERROR,
    NOT_FOUND,
    CONFLICT,
    PRODUCT_DISABLED,
    ADAPTER_UNAVAILABLE,
    REQUEST_EXPIRED,
    REPLAY_DETECTED,
    BINDING_MISMATCH,
    SUBSCRIPTION_INACTIVE,
    PAYMENT_NOT_VERIFIED,
    DEVICE_NOT_AUTHORIZED,
    CREDIT_INSUFFICIENT,
    SIGNING_UNAVAILABLE,
    BACKUP_INVALID,
    BACKUP_INCOMPATIBLE,
    RECOVERY_NOT_AUTHORIZED,
    STORAGE_FAILURE,
}

/**
 * Error domain aman tanpa stack trace atau secret.
 */
data class DomainError(
    val code: DomainErrorCode,
    val message: String,
    val field: String? = null,
)

/**
 * Hasil operasi domain eksplisit (fail-closed, tidak menelan error).
 */
sealed interface DomainResult<out T> {
    data class Success<out T>(val value: T) : DomainResult<T>
    data class Failure(val error: DomainError) : DomainResult<Nothing>

    val isSuccess: Boolean get() = this is Success
    val isFailure: Boolean get() = this is Failure

    fun getOrNull(): T? = when (this) {
        is Success -> value
        is Failure -> null
    }

    fun errorOrNull(): DomainError? = when (this) {
        is Success -> null
        is Failure -> error
    }
}

inline fun <T, R> DomainResult<T>.map(transform: (T) -> R): DomainResult<R> = when (this) {
    is DomainResult.Success -> DomainResult.Success(transform(value))
    is DomainResult.Failure -> this
}

inline fun <T, R> DomainResult<T>.flatMap(transform: (T) -> DomainResult<R>): DomainResult<R> = when (this) {
    is DomainResult.Success -> transform(value)
    is DomainResult.Failure -> this
}
