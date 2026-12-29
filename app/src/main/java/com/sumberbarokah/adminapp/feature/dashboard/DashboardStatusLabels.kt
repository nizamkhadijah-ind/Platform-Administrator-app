package com.sumberbarokah.adminapp.feature.dashboard

import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import java.util.Locale

/**
 * Pemetaan label bahasa Indonesia pada lapisan presentasi Beranda (T13).
 *
 * Seluruh enum internal, skema database, dan kontrak API tetap mempertahankan nilai aslinya.
 */
object DashboardStatusLabels {

    fun statusLabel(internalStatus: String): String = when (internalStatus) {
        "ISSUED" -> "Diterbitkan"
        "ACTIVE" -> "Aktif"
        "SUSPENDED" -> "Ditangguhkan"
        "REVOKED" -> "Dicabut"
        "SUPERSEDED" -> "Digantikan"
        "GRACE" -> "Masa Tenggang"
        "EXPIRED" -> "Kedaluwarsa"
        "TRIAL" -> "Uji Coba"
        "PENDING" -> "Menunggu"
        "CANCELLED" -> "Dibatalkan"
        "EXHAUSTED" -> "Habis"
        "RECORDED" -> "Tercatat"
        "PENDING_VERIFICATION" -> "Menunggu Verifikasi"
        "VERIFIED" -> "Terverifikasi"
        "REJECTED" -> "Ditolak"
        "VOIDED" -> "Dibatalkan"
        else -> internalStatus
            .lowercase(Locale.forLanguageTag("id-ID"))
            .replace('_', ' ')
            .replaceFirstChar { it.titlecase(Locale.forLanguageTag("id-ID")) }
    }

    fun outcomeLabel(outcome: AuditOutcome): String = when (outcome) {
        AuditOutcome.SUCCESS -> "Berhasil"
        AuditOutcome.FAILURE -> "Gagal"
    }

    fun actorLabel(actorType: AuditActorType, actorId: String?): String {
        val base = when (actorType) {
            AuditActorType.ADMIN -> "Administrator"
            AuditActorType.SYSTEM -> "Sistem"
        }
        val cleanId = actorId?.trim().orEmpty()
        return if (cleanId.isNotEmpty() && !cleanId.equals("admin-local", ignoreCase = true)) {
            "$base ($cleanId)"
        } else {
            base
        }
    }

    fun entityTypeLabel(entityType: String): String = when (entityType.lowercase(Locale.ROOT)) {
        "product" -> "Produk"
        "tenant" -> "Usaha Terdaftar"
        "device" -> "Perangkat"
        "device_binding_history" -> "Riwayat Perangkat"
        "plan" -> "Paket"
        "plan_entitlement" -> "Hak Paket"
        "subscription" -> "Langganan"
        "payment" -> "Pembayaran"
        "payment_allocation" -> "Alokasi Pembayaran"
        "credit_lot" -> "Lot Kredit"
        "credit_ledger" -> "Buku Besar Kredit"
        "license_record" -> "Lisensi"
        "issuance_request" -> "Permintaan Penerbitan"
        "signing_key" -> "Kunci Penandatangan"
        "backup_record" -> "Cadangan"
        "admin_security_state" -> "Keamanan Admin"
        else -> entityType
            .replace('_', ' ')
            .replaceFirstChar { it.titlecase(Locale.forLanguageTag("id-ID")) }
    }

    fun actionLabel(action: String): String = when (action.uppercase(Locale.ROOT)) {
        "LICENSE_ISSUED" -> "Lisensi Diterbitkan"
        "LICENSE_SUSPENDED" -> "Lisensi Ditangguhkan"
        "LICENSE_REVOKED" -> "Lisensi Dicabut"
        "PRODUCT_CREATED" -> "Produk Ditambahkan"
        "PRODUCT_UPDATED" -> "Produk Diperbarui"
        "PRODUCT_ACTIVATED" -> "Produk Diaktifkan"
        "PRODUCT_DEACTIVATED" -> "Produk Dinonaktifkan"
        "TENANT_CREATED", "TENANT_REGISTERED" -> "Usaha Terdaftar Ditambahkan"
        "TENANT_UPDATED" -> "Usaha Terdaftar Diperbarui"
        "DEVICE_REGISTERED" -> "Perangkat Didaftarkan"
        "DEVICE_AUTHORIZED" -> "Perangkat Diotorisasi"
        "DEVICE_SUSPENDED" -> "Perangkat Ditangguhkan"
        "DEVICE_REVOKED" -> "Perangkat Dicabut"
        "DEVICE_TRANSFERRED" -> "Perangkat Dipindahkan"
        "SUBSCRIPTION_ACTIVATED" -> "Langganan Diaktifkan"
        "SUBSCRIPTION_RENEWED" -> "Langganan Diperpanjang"
        "SUBSCRIPTION_PLAN_CHANGED" -> "Paket Langganan Diubah"
        "SUBSCRIPTION_SUSPENDED" -> "Langganan Ditangguhkan"
        "SUBSCRIPTION_CANCELLED" -> "Langganan Dibatalkan"
        "PAYMENT_RECORDED" -> "Pembayaran Dicatat"
        "PAYMENT_VERIFIED" -> "Pembayaran Diverifikasi"
        "PAYMENT_REJECTED" -> "Pembayaran Ditolak"
        "PAYMENT_ALLOCATED" -> "Pembayaran Dialokasikan"
        "CREDIT_GRANTED" -> "Kredit Mitra Ditambahkan"
        "CREDIT_ADJUSTED" -> "Kredit Mitra Disesuaikan"
        "BACKUP_CREATED" -> "Cadangan Dibuat"
        "BACKUP_RESTORED" -> "Cadangan Dipulihkan"
        else -> action
            .lowercase(Locale.forLanguageTag("id-ID"))
            .replace('_', ' ')
            .replaceFirstChar { it.titlecase(Locale.forLanguageTag("id-ID")) }
    }
}
