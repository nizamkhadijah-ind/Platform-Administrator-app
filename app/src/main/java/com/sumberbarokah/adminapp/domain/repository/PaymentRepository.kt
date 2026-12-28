package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocation
import com.sumberbarokah.adminapp.domain.model.PaymentAllocationTargetType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

interface PaymentRepository {
    suspend fun recordPayment(payment: Payment): DomainResult<Unit>
    suspend fun updatePayment(payment: Payment): DomainResult<Unit> =
        DomainResult.Failure(
            DomainError(DomainErrorCode.STORAGE_FAILURE, "updatePayment belum diimplementasikan."),
        )
    suspend fun getById(id: String): DomainResult<Payment?> =
        DomainResult.Failure(
            DomainError(DomainErrorCode.STORAGE_FAILURE, "getById belum diimplementasikan."),
        )
    fun observeById(id: String): Flow<Payment?> = emptyFlow()
    suspend fun getByPaymentId(paymentId: String): DomainResult<Payment?>
    fun observeAllPayments(): Flow<List<Payment>>
    suspend fun countPayments(): DomainResult<Int>

    suspend fun createAllocation(allocation: PaymentAllocation): DomainResult<Unit>
    suspend fun getAllocationById(id: String): DomainResult<PaymentAllocation?>
    fun observeAllocationsByPayment(paymentIdRef: String): Flow<List<PaymentAllocation>>
    suspend fun getAllocationsByPayment(paymentIdRef: String): DomainResult<List<PaymentAllocation>> =
        DomainResult.Failure(
            DomainError(DomainErrorCode.STORAGE_FAILURE, "getAllocationsByPayment belum diimplementasikan."),
        )
    suspend fun getAllocationsByTarget(
        targetType: PaymentAllocationTargetType,
        targetId: String,
    ): DomainResult<List<PaymentAllocation>> = DomainResult.Success(emptyList())
    suspend fun getAllocatedTotalForPayment(paymentIdRef: String): DomainResult<Long> =
        DomainResult.Failure(
            DomainError(DomainErrorCode.STORAGE_FAILURE, "getAllocatedTotalForPayment belum diimplementasikan."),
        )
    suspend fun countAllocations(): DomainResult<Int>
}
