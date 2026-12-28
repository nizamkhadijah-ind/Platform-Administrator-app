package com.sumberbarokah.adminapp.data.repository

import com.sumberbarokah.adminapp.data.local.dao.PaymentAllocationDao
import com.sumberbarokah.adminapp.data.local.dao.PaymentDao
import com.sumberbarokah.adminapp.data.local.dao.ProductDao
import com.sumberbarokah.adminapp.data.local.dao.TenantDao
import com.sumberbarokah.adminapp.data.local.mapper.toDomain
import com.sumberbarokah.adminapp.data.local.mapper.toEntity
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocation
import com.sumberbarokah.adminapp.domain.model.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.domain.repository.PaymentRepository
import com.sumberbarokah.adminapp.domain.usecase.common.RelationValidator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class PaymentRepositoryImpl @Inject constructor(
    private val productDao: ProductDao,
    private val tenantDao: TenantDao,
    private val paymentDao: PaymentDao,
    private val paymentAllocationDao: PaymentAllocationDao,
) : PaymentRepository {

    override suspend fun recordPayment(payment: Payment): DomainResult<Unit> =
        runStorageOperation("memvalidasi dan mencatat pembayaran") {
            val product = productDao.getByProductId(payment.productId)?.toDomain()
            val tenant = tenantDao.getByTenantId(payment.tenantId)?.toDomain()
            val validation = RelationValidator.validatePaymentForRecord(payment, product, tenant)
            if (validation is DomainResult.Failure) return validation
            paymentDao.insert(payment.toEntity())
        }

    override suspend fun updatePayment(payment: Payment): DomainResult<Unit> =
        runStorageOperation("memperbarui pembayaran") {
            val updatedRows = paymentDao.update(payment.toEntity())
            if (updatedRows == 0) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Pembayaran ${payment.paymentId} tidak ditemukan.", "id"),
                )
            }
        }

    override suspend fun getById(id: String): DomainResult<Payment?> =
        runStorageOperation("membaca pembayaran") {
            paymentDao.getById(id)?.toDomain()
        }

    override fun observeById(id: String): Flow<Payment?> =
        paymentDao.observeById(id).map { it?.toDomain() }

    override suspend fun getByPaymentId(paymentId: String): DomainResult<Payment?> =
        runStorageOperation("membaca pembayaran") {
            paymentDao.getByPaymentId(paymentId)?.toDomain()
        }

    override fun observeAllPayments(): Flow<List<Payment>> =
        paymentDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun countPayments(): DomainResult<Int> =
        runStorageOperation("menghitung pembayaran") { paymentDao.count() }

    override suspend fun createAllocation(allocation: PaymentAllocation): DomainResult<Unit> =
        runStorageOperation("memvalidasi dan menyimpan alokasi pembayaran") {
            val payment = paymentDao.getById(allocation.paymentIdRef)?.toDomain()
            val existingTotal = paymentAllocationDao.getAllocatedTotalForPayment(allocation.paymentIdRef)
            val validation = RelationValidator.validatePaymentAllocation(
                allocation = allocation,
                payment = payment,
                existingAllocatedTotal = existingTotal,
            )
            if (validation is DomainResult.Failure) return validation
            paymentAllocationDao.insert(allocation.toEntity())
        }

    override suspend fun getAllocationById(id: String): DomainResult<PaymentAllocation?> =
        runStorageOperation("membaca alokasi pembayaran") {
            paymentAllocationDao.getById(id)?.toDomain()
        }

    override fun observeAllocationsByPayment(paymentIdRef: String): Flow<List<PaymentAllocation>> =
        paymentAllocationDao.observeByPayment(paymentIdRef)
            .map { entities -> entities.map { it.toDomain() } }

    override suspend fun getAllocationsByPayment(paymentIdRef: String): DomainResult<List<PaymentAllocation>> =
        runStorageOperation("membaca daftar alokasi pembayaran") {
            paymentAllocationDao.getByPayment(paymentIdRef).map { it.toDomain() }
        }

    override suspend fun getAllocationsByTarget(
        targetType: PaymentAllocationTargetType,
        targetId: String,
    ): DomainResult<List<PaymentAllocation>> =
        runStorageOperation("membaca alokasi pembayaran menurut target") {
            paymentAllocationDao.getByTarget(targetType.toEntity(), targetId).map { it.toDomain() }
        }

    override suspend fun getAllocatedTotalForPayment(paymentIdRef: String): DomainResult<Long> =
        runStorageOperation("menghitung total alokasi pembayaran") {
            paymentAllocationDao.getAllocatedTotalForPayment(paymentIdRef)
        }

    override suspend fun countAllocations(): DomainResult<Int> =
        runStorageOperation("menghitung alokasi pembayaran") { paymentAllocationDao.count() }
}
