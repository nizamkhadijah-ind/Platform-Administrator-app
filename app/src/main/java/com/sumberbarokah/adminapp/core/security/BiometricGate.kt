package com.sumberbarokah.adminapp.core.security

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat

/**
 * Status ketersediaan biometrik perangkat untuk convenience unlock opsional.
 */
enum class BiometricAvailability {
    AVAILABLE,
    NOT_ENROLLED,
    UNAVAILABLE,
}

/**
 * Pembungkus platform `android.hardware.biometrics.BiometricPrompt` (API 28+) tanpa
 * dependency eksternal tambahan. Hanya dipakai sebagai kemudahan membuka App Lock lokal,
 * bukan pengganti PIN pada autentikasi ulang sensitif atau Root-authorized recovery.
 */
object BiometricGate {

    fun checkAvailability(context: Context): BiometricAvailability {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return BiometricAvailability.UNAVAILABLE
        }
        val manager = context.getSystemService(BiometricManager::class.java)
            ?: return BiometricAvailability.UNAVAILABLE
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            manager.canAuthenticate()
        }
        return when (result) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricAvailability.AVAILABLE
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAvailability.NOT_ENROLLED
            else -> BiometricAvailability.UNAVAILABLE
        }
    }

    fun authenticate(
        context: Context,
        title: String,
        subtitle: String,
        negativeButtonText: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
        onCancelled: () -> Unit,
    ): CancellationSignal? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            onError("Biometrik tidak tersedia pada versi Android ini.")
            return null
        }
        val availability = checkAvailability(context)
        if (availability != BiometricAvailability.AVAILABLE) {
            onError("Biometrik belum aktif atau tidak tersedia pada perangkat.")
            return null
        }

        val executor = ContextCompat.getMainExecutor(context)
        val signal = CancellationSignal()
        val prompt = BiometricPrompt.Builder(context)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButton(negativeButtonText, executor) { _, _ -> onCancelled() }
            .build()

        prompt.authenticate(
            signal,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                    ) {
                        onCancelled()
                    } else {
                        onError("Autentikasi biometrik gagal. Silakan gunakan PIN administrator.")
                    }
                }

                override fun onAuthenticationFailed() {
                    // Biarkan prompt Android menampilkan percobaan ulang.
                }
            },
        )
        return signal
    }
}
