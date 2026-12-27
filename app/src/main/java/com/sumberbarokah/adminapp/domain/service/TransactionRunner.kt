package com.sumberbarokah.adminapp.domain.service

import com.sumberbarokah.adminapp.domain.model.DomainResult

/**
 * Abstraksi transaksi atomik agar mutasi domain kritis dan audit event dapat
 * di-commit atau di-rollback bersama dalam satu transaksi penyimpanan.
 *
 * Implementasi produksi memakai Room `withTransaction` (lihat `RoomTransactionRunner`).
 */
interface TransactionRunner {
    suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T>
}
