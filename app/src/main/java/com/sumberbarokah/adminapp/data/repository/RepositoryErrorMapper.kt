package com.sumberbarokah.adminapp.data.repository

import android.database.sqlite.SQLiteConstraintException
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import kotlinx.coroutines.CancellationException

/**
 * Menjalankan operasi penyimpanan Room dengan pemetaan error yang aman
 * (tanpa stack trace/secret, serta meneruskan CancellationException).
 */
internal suspend inline fun <T> runStorageOperation(
    operationDescription: String,
    block: () -> T,
): DomainResult<T> = try {
    DomainResult.Success(block())
} catch (ce: CancellationException) {
    throw ce
} catch (_: SQLiteConstraintException) {
    DomainResult.Failure(
        DomainError(
            code = DomainErrorCode.CONFLICT,
            message = "Data melanggar batasan keunikan atau relasi saat $operationDescription.",
        ),
    )
} catch (_: IllegalArgumentException) {
    DomainResult.Failure(
        DomainError(
            code = DomainErrorCode.VALIDATION_ERROR,
            message = "Data tidak valid atau memuat nilai enum tidak dikenal saat $operationDescription.",
        ),
    )
} catch (_: Throwable) {
    DomainResult.Failure(
        DomainError(
            code = DomainErrorCode.STORAGE_FAILURE,
            message = "Gagal mengakses penyimpanan lokal saat $operationDescription.",
        ),
    )
}
