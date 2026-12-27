package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocation
import kotlinx.coroutines.flow.Flow

interface PaymentRepository {
    suspend fun recordPayment(payment: Payment): DomainResult<Unit>
    suspend fun getByPaymentId(paymentId: String): DomainResult<Payment?>
    fun observeAllPayments(): Flow<List<Payment>>
    suspend fun countPayments(): DomainResult<Int>

    suspend fun createAllocation(allocation: PaymentAllocation): DomainResult<Unit>
    suspend fun getAllocationById(id: String): DomainResult<PaymentAllocation?>
    fun observeAllocationsByPayment(paymentIdRef: String): Flow<List<PaymentAllocation>>
    suspend fun countAllocations(): DomainResult<Int>
}
