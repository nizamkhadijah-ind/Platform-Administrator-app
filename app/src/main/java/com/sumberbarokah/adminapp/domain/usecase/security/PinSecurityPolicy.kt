package com.sumberbarokah.adminapp.domain.usecase.security

import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Salted PIN verifier hasil derivasi PBKDF2-HMAC-SHA256. Tidak menyimpan PIN plaintext.
 */
data class SaltedPinVerifier(
    val verifier: String,
    val saltBase64: String,
) {
    override fun toString(): String = "SaltedPinVerifier([REDACTED])"
}

/**
 * Kebijakan keamanan PIN, hashing PBKDF2-HMAC-SHA256, perbandingan constant-time,
 * dan throttling/lockout progresif untuk akses administrator lokal.
 *
 * Pure Kotlin / JDK standard API (API 26+ dan JVM 17) tanpa dependency tambahan.
 */
class PinSecurityPolicy(
    private val iterationCount: Int = DEFAULT_ITERATIONS,
    private val secureRandom: SecureRandom = SecureRandom(),
) {
    init {
        require(iterationCount >= MIN_ALLOWED_ITERATIONS) {
            "Iterasi PBKDF2 minimal $MIN_ALLOWED_ITERATIONS."
        }
    }

    fun validateNewPin(pin: CharArray, confirmation: CharArray): DomainResult<Unit> {
        if (pin.isEmpty()) {
            return validationFailure("PIN administrator wajib diisi.", "pin")
        }
        if (pin.size < MIN_PIN_LENGTH || pin.size > MAX_PIN_LENGTH) {
            return validationFailure(
                "PIN administrator harus terdiri dari $MIN_PIN_LENGTH hingga $MAX_PIN_LENGTH digit.",
                "pin",
            )
        }
        if (pin.any { it !in '0'..'9' }) {
            return validationFailure("PIN administrator hanya boleh berisi angka (0-9).", "pin")
        }
        if (pin.all { it == pin[0] }) {
            return validationFailure(
                "PIN administrator tidak boleh menggunakan digit yang seluruhnya sama.",
                "pin",
            )
        }
        if (confirmation.isEmpty()) {
            return validationFailure("Konfirmasi PIN wajib diisi.", "pinConfirmation")
        }
        if (!constantTimeEquals(pin, confirmation)) {
            return validationFailure("PIN dan konfirmasi PIN tidak cocok.", "pinConfirmation")
        }
        return DomainResult.Success(Unit)
    }

    fun validatePinSyntaxForEntry(pin: CharArray): DomainResult<Unit> {
        if (pin.isEmpty()) {
            return validationFailure("PIN administrator wajib diisi.", "pin")
        }
        if (pin.size < MIN_PIN_LENGTH || pin.size > MAX_PIN_LENGTH || pin.any { it !in '0'..'9' }) {
            return validationFailure(
                "Format PIN tidak valid ($MIN_PIN_LENGTH-$MAX_PIN_LENGTH digit).",
                "pin",
            )
        }
        return DomainResult.Success(Unit)
    }

    fun createVerifier(pin: CharArray): SaltedPinVerifier {
        val salt = ByteArray(SALT_BYTE_LENGTH)
        secureRandom.nextBytes(salt)
        val saltBase64 = Base64.getEncoder().encodeToString(salt)
        val derived = deriveKey(pin, salt, iterationCount)
        try {
            val hashBase64 = Base64.getEncoder().encodeToString(derived)
            return SaltedPinVerifier(
                verifier = "$VERIFIER_PREFIX$$iterationCount$$hashBase64",
                saltBase64 = saltBase64,
            )
        } finally {
            derived.fill(0)
            salt.fill(0)
        }
    }

    fun verifyPin(
        pin: CharArray,
        storedVerifier: String?,
        storedSaltBase64: String?,
    ): Boolean {
        if (storedVerifier.isNullOrBlank() || storedSaltBase64.isNullOrBlank()) return false
        if (pin.isEmpty()) return false

        val parts = storedVerifier.split('$')
        if (parts.size != 3 || parts[0] != VERIFIER_PREFIX) return false
        val iterations = parts[1].toIntOrNull() ?: return false
        if (iterations < MIN_ALLOWED_ITERATIONS || iterations > MAX_ALLOWED_ITERATIONS) return false

        val salt = try {
            Base64.getDecoder().decode(storedSaltBase64)
        } catch (_: IllegalArgumentException) {
            return false
        }
        val expectedHash = try {
            Base64.getDecoder().decode(parts[2])
        } catch (_: IllegalArgumentException) {
            salt.fill(0)
            return false
        }
        if (salt.size < SALT_BYTE_LENGTH || expectedHash.size != DERIVED_KEY_BYTES) {
            salt.fill(0)
            expectedHash.fill(0)
            return false
        }

        val actualHash = deriveKey(pin, salt, iterations)
        return try {
            MessageDigest.isEqual(expectedHash, actualHash)
        } finally {
            salt.fill(0)
            expectedHash.fill(0)
            actualHash.fill(0)
        }
    }

    fun computeLockoutUntil(failedAttempts: Int, nowEpochMs: Long): Long? {
        if (failedAttempts < LOCKOUT_THRESHOLD) return null
        val durationMs = when (failedAttempts) {
            LOCKOUT_THRESHOLD -> 30_000L
            LOCKOUT_THRESHOLD + 1 -> 60_000L
            LOCKOUT_THRESHOLD + 2 -> 300_000L
            LOCKOUT_THRESHOLD + 3 -> 900_000L
            else -> 1_800_000L
        }
        return nowEpochMs + durationMs
    }

    fun remainingAttemptsBeforeLockout(failedAttempts: Int): Int =
        (LOCKOUT_THRESHOLD - failedAttempts).coerceAtLeast(0)

    private fun deriveKey(pin: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin, salt, iterations, DERIVED_KEY_BITS)
        return try {
            SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun constantTimeEquals(a: CharArray, b: CharArray): Boolean {
        val maxLen = maxOf(a.size, b.size)
        var diff = a.size xor b.size
        for (i in 0 until maxLen) {
            val ca = if (i < a.size) a[i].code else 0
            val cb = if (i < b.size) b[i].code else 0
            diff = diff or (ca xor cb)
        }
        return diff == 0
    }

    private fun validationFailure(message: String, field: String): DomainResult.Failure =
        DomainResult.Failure(DomainError(DomainErrorCode.VALIDATION_ERROR, message, field))

    companion object {
        const val MIN_PIN_LENGTH: Int = 6
        const val MAX_PIN_LENGTH: Int = 12
        const val LOCKOUT_THRESHOLD: Int = 5
        const val REAUTH_TTL_MS: Long = 120_000L

        const val DEFAULT_ITERATIONS: Int = 120_000
        const val MIN_ALLOWED_ITERATIONS: Int = 1_000
        const val MAX_ALLOWED_ITERATIONS: Int = 1_000_000

        private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
        private const val VERIFIER_PREFIX = "pbkdf2-sha256"
        private const val SALT_BYTE_LENGTH = 16
        private const val DERIVED_KEY_BITS = 256
        private const val DERIVED_KEY_BYTES = DERIVED_KEY_BITS / 8

        fun zeroize(chars: CharArray?) {
            chars?.fill('\u0000')
        }
    }
}
