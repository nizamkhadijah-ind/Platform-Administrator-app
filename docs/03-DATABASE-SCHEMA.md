# 03 — DATABASE SCHEMA
# PLATFORM ADMINISTRATOR APP

**Status:** Baseline skema logis — Fase 2  
**Database:** Room / SQLite lokal  
**Repository:** nizamkhadijah-ind/Platform-Administrator-app

## 1. Prinsip Database

- Database lokal Admin App adalah sumber data administrasi platform, bukan database operasional POS/Laundry.
- Primary key internal menggunakan UUID string.
- ID bisnis yang berasal dari kontrak (product_id, tenant_id, device_id, license_id, request_id) disimpan persis dan diberi unique/index sesuai lingkupnya.
- Timestamp disimpan sebagai INTEGER UTC epoch milliseconds.
- Nominal uang disimpan INTEGER Rupiah utuh; tidak menggunakan REAL/FLOAT.
- Kuantitas kredit disimpan INTEGER.
- Boolean disimpan INTEGER 0/1.
- Enum disimpan sebagai TEXT dengan validasi domain.
- Foreign key aktif; penghapusan berantai untuk histori finansial/lisensi dilarang.
- Record historis menggunakan status/revocation, bukan hard delete (pengecualian tunggal yang terkontrol hanya untuk penghapusan row perangkat berstatus `REJECTED` pada tabel `devices` guna mengizinkan pendaftaran ulang identitas instalasi yang sama, dengan tetap mempertahankan seluruh data domain lain dan histori audit secara fisik).
- Seluruh tabel memiliki created_at; tabel mutable memiliki updated_at.
- Semua perubahan yang memengaruhi hak, pembayaran, perangkat, lisensi, kredit, atau audit dilakukan dalam transaksi Room.

## 2. Tabel dan Kolom

### 2.1 products

Registry produk.

| Kolom | Tipe | Aturan |
|---|---|---|
| id | TEXT | PK UUID |
| product_id | TEXT | NOT NULL UNIQUE, uppercase stable ID |
| name | TEXT | NOT NULL |
| application_id | TEXT | nullable sampai diketahui |
| android_namespace | TEXT | nullable sampai diketahui |
| current_contract_version | TEXT | NOT NULL |
| adapter_key | TEXT | NOT NULL |
| integration_status | TEXT | ENABLED / DISABLED_PENDING_CONTRACT / DISABLED |
| status | TEXT | ACTIVE / INACTIVE |
| metadata_json | TEXT | NOT NULL, default {} |
| created_at | INTEGER | NOT NULL |
| updated_at | INTEGER | NOT NULL |

Validasi: product_id tidak boleh berubah setelah produk memiliki tenant/issuance. Nonaktifkan, jangan hapus.

Seed awal:
- POS_PARFUM — adapter aktif setelah kontrak POS diverifikasi.
- LAUNDRY_MANAGEMENT — DISABLED_PENDING_CONTRACT; Product Registry tersedia, QR adapter tidak aktif.

### 2.2 tenants

Tenant selalu milik satu produk. Identitas tenant_id berasal dari aplikasi produk; id adalah primary key internal Admin App (centralBusinessId).

| Kolom | Tipe | Aturan |
|---|---|---|
| id | TEXT | PK UUID; centralBusinessId untuk pemetaan lintas aplikasi |
| tenant_id | TEXT | NOT NULL UNIQUE; UUID stabil yang dibuat aplikasi produk, tidak dibuat ulang oleh Admin App |
| product_id | TEXT | NOT NULL FK products.product_id |
| customer_model | TEXT | NOT NULL: STANDARD_SUBSCRIPTION / PERFUME_PARTNER_CREDIT / NOT_APPLICABLE |
| display_name | TEXT | NOT NULL |
| owner_name | TEXT | nullable |
| contact_phone | TEXT | nullable |
| email | TEXT | nullable |
| business_reference | TEXT | nullable |
| status | TEXT | ACTIVE / SUSPENDED / CLOSED |
| notes | TEXT | nullable |
| created_at | INTEGER | NOT NULL |
| updated_at | INTEGER | NOT NULL |

Index: (product_id, status), display_name. Tenant lintas produk tidak otomatis digabung walaupun pemilik sama.
Aturan integrasi: CreateOrResolveTenantFromProductRequest mengisi tenant_id persis dari QR Request yang tervalidasi dan mengembalikan id sebagai centralBusinessId. Unique constraint tenant_id mencegah duplikasi; resolve wajib memeriksa product_id dan customer_model agar ID yang sama tidak terikat pada identitas/model berbeda.

### 2.3 devices

Identitas instalasi aplikasi produk, status otorisasi, dan public-key identity perangkat POS yang telah diverifikasi.

| Kolom | Tipe | Aturan |
|---|---|---|
| id | TEXT | PK UUID |
| device_id | TEXT | NOT NULL |
| product_id | TEXT | NOT NULL FK products.product_id |
| tenant_id | TEXT | NOT NULL FK tenants.tenant_id |
| device_label | TEXT | nullable |
| app_version | TEXT | nullable |
| contract_version | TEXT | nullable |
| signing_public_key_spki_b64 | TEXT | nullable untuk perangkat lama/non-POS; public key ECDSA P-256 X.509 SPKI, bukan private key. Fingerprint SHA-256 dihitung dari SPKI saat validasi, tidak disimpan terpisah. |
| status | TEXT | PENDING / ACTIVE / SUSPENDED / REJECTED / REVOKED |
| first_seen_at | INTEGER | nullable |
| authorized_at | INTEGER | nullable |
| revoked_at | INTEGER | nullable |
| created_at | INTEGER | NOT NULL |
| updated_at | INTEGER | NOT NULL |

Constraint: UNIQUE(product_id, tenant_id, device_id). Validasi bahwa tenant.product_id sama dengan devices.product_id. Jangan gunakan IMEI/serial hardware. Penambahan nilai enum `REJECTED` pada kolom `TEXT` bersifat backward-compatible tanpa mengubah nama tabel/kolom maupun memerlukan migrasi destruktif.

Aturan siklus hidup & retensi perangkat:
- **Pemulihan perangkat `REVOKED`:** Perangkat berstatus `REVOKED` tidak dapat diotorisasi ulang otomatis lewat QR Request, tetapi dapat dipulihkan secara eksplisit melalui UI Device Registry tanpa QR Request/Response baru. Pemulihan wajib mempertahankan row `devices.id`, `device_id`, `product_id`, `tenant_id`, `signing_public_key_spki_b64` (beserta fingerprint SHA-256 yang dihitung darinya), dan `first_seen_at` yang sama. Pemulihan hanya boleh mengembalikan `status = ACTIVE` (memperbarui `authorized_at` dan `updated_at`) setelah lolos validasi identitas, binding aktif produk/tenant, dan kelayakan lisensi/kuota. Nilai `revoked_at` historis maupun seluruh baris `REVOKED` sebelumnya di `device_binding_history` dan `audit_events` tidak boleh dihapus.
- **Penghapusan perangkat `REJECTED`:** Hanya perangkat dengan `status = REJECTED` yang boleh dihapus dari tabel `devices` melalui UI dengan dialog konfirmasi dan autentikasi ulang. Sebelum menghapus, transaksi wajib memverifikasi tidak ada `license_records.device_id_ref` dan tidak ada `device_binding_history.related_device_id_ref` milik perangkat lain yang menunjuk ke `devices.id` perangkat tersebut (`ForeignKey.RESTRICT`). Setelah row `devices` `REJECTED` dihapus, constraint `UNIQUE(product_id, tenant_id, device_id)` tidak lagi memblokir pendaftaran baru bagi `device_id` yang sama. Penghapusan ini dilarang menghapus data `tenants`, `payments`, `payment_allocations`, `subscriptions`, `license_records`, `issuance_requests`, `credit_lots`, `credit_ledger`, histori perangkat lain, atau `audit_events`.

Aturan kunci POS:
- Hanya public key SPKI disimpan; fingerprint SHA-256 dihitung dari SPKI saat setiap validasi. Private key POS tetap non-exportable di Android Keystore.
- Key binding pertama hanya dilakukan setelah request signature valid dan pairing code pada POS serta Admin cocok secara manual; waktu dan aktor tercatat pada `device_binding_history`.
- Jika SPKI sudah terikat, perubahan key wajib ditolak; pergantian hanya melalui transfer/re-enrollment eksplisit dengan audit.
- Kolom key boleh NULL untuk record historis/non-POS. Adapter POS v2 produksi wajib menolak device yang belum memiliki SPKI terikat.
- Jangan menaruh ECDH private key, AES catalog key, shared secret, wrapping key, atau PIN pada tabel ini.
### 2.4 device_binding_history

Histori binding dan perpindahan perangkat.

| Kolom | Tipe | Aturan |
|---|---|---|
| id | TEXT | PK UUID |
| device_id_ref | TEXT | NOT NULL FK devices.id; perangkat asal/objek histori |
| related_device_id_ref | TEXT | nullable FK devices.id; perangkat pengganti/tujuan pada transfer |
| action | TEXT | REGISTERED / AUTHORIZED / SUSPENDED / REJECTED / REVOKED / REACTIVATED / TRANSFERRED |
| previous_status | TEXT | nullable |
| new_status | TEXT | NOT NULL |
| reason | TEXT | NOT NULL |
| occurred_at | INTEGER | NOT NULL |
| audit_id | TEXT | nullable FK audit_events.id |

Penambahan nilai enum `REJECTED` dan `REACTIVATED` pada kolom `TEXT` bersifat backward-compatible tanpa mengubah struktur tabel/kolom yang sudah berjalan.
- **Pada pemulihan perangkat `REVOKED`:** tambahkan entri baru (`action = REACTIVATED`, `previous_status = REVOKED`, `new_status = ACTIVE`, `reason`, `occurred_at`, `audit_id`) secara append-only; entri `REVOKED` atau `TRANSFERRED` sebelumnya wajib tetap tersimpan utuh dan tidak boleh dihapus.
- **Pada transfer:** dicatat pada perangkat asal dengan `related_device_id_ref` menuju perangkat pengganti; perangkat asal dicabut dan perangkat tujuan didaftarkan/diotorisasi dalam satu transaksi. Simpan event `REGISTERED`/`AUTHORIZED`/`TRANSFERRED` untuk perangkat tujuan. Validasi batas perangkat aktif sebelum commit.
- **Pada penghapusan perangkat `REJECTED`:** histori perangkat aktif/suspended/revoked/transferred tidak pernah dihapus. Khusus perangkat `REJECTED` yang lolos pengecekan tanpa `license_records` dan tanpa referensi `related_device_id_ref` dari perangkat lain, entri `device_binding_history` milik langsung perangkat `REJECTED` tersebut (`device_id_ref = target.id`) dapat dibersihkan dalam transaksi penghapusan guna memenuhi `ForeignKey.RESTRICT` ke `devices.id`, sesudah event audit penghapusan (`audit_events`) dipastikan tersimpan. Histori milik perangkat lain wajib tetap utuh.

### 2.5 plans

Definisi paket per produk.

| Kolom | Tipe | Aturan |
|---|---|---|
| id | TEXT | PK UUID |
| plan_id | TEXT | NOT NULL UNIQUE |
| product_id | TEXT | NOT NULL FK products.product_id |
| name | TEXT | NOT NULL |
| price_amount | INTEGER | NOT NULL, >= 0 |
| currency | TEXT | NOT NULL, default IDR |
| duration_days | INTEGER | nullable; > 0 untuk paket berdurasi |
| plan_type | TEXT | SUBSCRIPTION / DEMO / LIFETIME / CUSTOM |
| status | TEXT | ACTIVE / INACTIVE |
| grace_days | INTEGER | NOT NULL, >= 0 |
| max_devices | INTEGER | nullable; > 0 bila dibatasi |
| created_at | INTEGER | NOT NULL |
| updated_at | INTEGER | NOT NULL |

Harga/durasi/grace per produk; jangan hardcode aturan POS untuk Laundry. Paket historis tidak dihapus; ubah status.

### 2.6 plan_entitlements

Capability eksplisit per paket.

| Kolom | Tipe | Aturan |
|---|---|---|
| id | TEXT | PK UUID |
| plan_id_ref | TEXT | NOT NULL FK plans.id |
| entitlement_key | TEXT | NOT NULL |
| entitlement_value | TEXT | NOT NULL |
| created_at | INTEGER | NOT NULL |

Constraint UNIQUE(plan_id_ref, entitlement_key). Nilai berupa string terstruktur yang divalidasi adapter/domain. Jangan memakai nama paket sebagai pengganti entitlement.

### 2.7 subscriptions

Masa aktif dan entitlement tenant untuk produk model subscription.

| Kolom | Tipe | Aturan |
|---|---|---|
| id | TEXT | PK UUID |
| subscription_id | TEXT | NOT NULL UNIQUE |
| product_id | TEXT | NOT NULL FK products.product_id |
| tenant_id | TEXT | NOT NULL FK tenants.tenant_id |
| plan_id_ref | TEXT | NOT NULL FK plans.id |
| status | TEXT | PENDING / TRIAL / ACTIVE / GRACE / EXPIRED / SUSPENDED / CANCELLED |
| started_at | INTEGER | NOT NULL |
| valid_until | INTEGER | NOT NULL |
| grace_until | INTEGER | nullable |
| auto_renew | INTEGER | NOT NULL default 0 |
| source | TEXT | MANUAL_PAYMENT / DEMO / ADMIN_ADJUSTMENT |
| created_at | INTEGER | NOT NULL |
| updated_at | INTEGER | NOT NULL |

Index: (tenant_id, status), (product_id, valid_until). Subscription harus cocok dengan product_id pada plan dan tenant. Perpanjangan menghitung valid_until baru secara atomik dan menggunakan waktu dasar yang benar (masa aktif tersisa bila belum expired). Model kredit mitra Laundry tidak boleh dibuat sebagai subscription.

### 2.8 payments

Pembayaran manual yang diajukan/dicatat.

| Kolom | Tipe | Aturan |
|---|---|---|
| id | TEXT | PK UUID |
| payment_id | TEXT | NOT NULL UNIQUE |
| product_id | TEXT | NOT NULL FK products.product_id |
| tenant_id | TEXT | NOT NULL FK tenants.tenant_id |
| amount | INTEGER | NOT NULL, > 0 |
| currency | TEXT | NOT NULL, default IDR |
| method | TEXT | NOT NULL (CASH / BANK_TRANSFER / OTHER) |
| reference_number | TEXT | nullable |
| proof_uri | TEXT | nullable, lokasi file privat lokal |
| paid_at | INTEGER | nullable |
| status | TEXT | RECORDED / PENDING_VERIFICATION / VERIFIED / REJECTED / VOIDED |
| verified_at | INTEGER | nullable |
| verification_note | TEXT | nullable |
| created_at | INTEGER | NOT NULL |
| updated_at | INTEGER | NOT NULL |

Index: (tenant_id, status), paid_at. Verifikasi memerlukan administrator dan audit. Jangan menyimpan nomor rekening/kredensial pembayaran yang tidak diperlukan.

### 2.9 payment_allocations

Menghubungkan pembayaran terverifikasi ke kewajiban tertentu tanpa mencampur payment dan issuance.

| Kolom | Tipe | Aturan |
|---|---|---|
| id | TEXT | PK UUID |
| payment_id_ref | TEXT | NOT NULL FK payments.id |
| target_type | TEXT | SUBSCRIPTION / CREDIT_LOT |
| target_id | TEXT | NOT NULL |
| allocated_amount | INTEGER | NOT NULL, > 0 |
| created_at | INTEGER | NOT NULL |

Total alokasi tidak boleh melebihi nominal pembayaran terverifikasi. Validasi target dilakukan domain transaction karena target_type polimorfik.

### 2.10 license_records

Snapshot lisensi yang diterbitkan untuk tenant/perangkat.

| Kolom | Tipe | Aturan |
|---|---|---|
| id | TEXT | PK UUID |
| license_id | TEXT | NOT NULL UNIQUE |
| product_id | TEXT | NOT NULL FK products.product_id |
| tenant_id | TEXT | NOT NULL FK tenants.tenant_id |
| device_id_ref | TEXT | NOT NULL FK devices.id |
| subscription_id_ref | TEXT | nullable FK subscriptions.id |
| plan_id_ref | TEXT | nullable FK plans.id |
| license_sequence | INTEGER | NOT NULL, > 0 |
| status | TEXT | ISSUED / ACTIVE / SUSPENDED / REVOKED / SUPERSEDED |
| issued_at | INTEGER | NOT NULL |
| valid_from | INTEGER | NOT NULL |
| valid_until | INTEGER | NOT NULL |
| entitlement_snapshot_json | TEXT | NOT NULL |
| contract_version | TEXT | NOT NULL |
| schema_version | INTEGER | NOT NULL |
| key_id | TEXT | NOT NULL |
| payload_digest | TEXT | NOT NULL |
| signature | TEXT | NOT NULL |
| created_at | INTEGER | NOT NULL |

Constraint: UNIQUE(product_id, tenant_id, device_id_ref, license_sequence). Sequence harus monotonik per binding sesuai kontrak produk. Simpan signature dan payload yang diperlukan untuk audit/verifikasi; jangan simpan private key.

### 2.11 issuance_requests

Idempotency dan jejak QR Request yang telah diproses.

| Kolom | Tipe | Aturan |
|---|---|---|
| id | TEXT | PK UUID |
| request_id | TEXT | NOT NULL |
| product_id | TEXT | NOT NULL FK products.product_id |
| tenant_id | TEXT | NOT NULL FK tenants.tenant_id |
| device_id | TEXT | NOT NULL |
| challenge_digest | TEXT | NOT NULL |
| request_digest | TEXT | NOT NULL |
| contract_version | TEXT | NOT NULL |
| received_at | INTEGER | NOT NULL |
| expires_at | INTEGER | NOT NULL |
| status | TEXT | RECEIVED / APPROVED / REJECTED / ISSUED / EXPIRED |
| rejection_code | TEXT | nullable |
| license_record_id | TEXT | nullable FK license_records.id |
| response_digest | TEXT | nullable |
| created_at | INTEGER | NOT NULL |
| updated_at | INTEGER | NOT NULL |

Constraint UNIQUE(product_id, request_id); tambahkan unique digest sesuai aturan kontrak. Simpan digest, bukan QR payload sensitif utuh bila tidak diperlukan. Request expired/replay ditolak. Idempotent retry mengembalikan hasil yang sama sesuai kebijakan kontrak, tidak menerbitkan license sequence baru.

### 2.12 signing_keys

Metadata kunci; bukan private key.

| Kolom | Tipe | Aturan |
|---|---|---|
| id | TEXT | PK UUID |
| key_id | TEXT | NOT NULL UNIQUE |
| key_role | TEXT | ADMIN_SIGNING / PRODUCT_VERIFY / ROOT_AUTHORITY |
| algorithm | TEXT | nullable sampai disetujui |
| public_key_pem | TEXT | nullable |
| public_key_fingerprint | TEXT | nullable |
| keystore_alias | TEXT | nullable; alias saja |
| status | TEXT | PENDING / ACTIVE / RETIRED / REVOKED |
| valid_from | INTEGER | nullable |
| valid_until | INTEGER | nullable |
| root_certificate | TEXT | nullable; sertifikat publik |
| created_at | INTEGER | NOT NULL |
| updated_at | INTEGER | NOT NULL |

Tidak ada kolom `private_key` pada Room. Jangan pernah menyimpan Root private key atau Administrator private key plaintext di database, SharedPreferences, log, atau backup database (`SBADM-BKP`). Private key Admin recoverable disimpan terenkripsi lokal (AES-256-GCM dengan kunci pembungkus Android Keystore) di internal app storage dan hanya dapat diekspor melalui file cadangan kunci terenkripsi terpisah (`SBADM-KEY`). Alias `recoverable_admin_signing_<keyId>` membedakan kunci recoverable dari kunci legacy non-exportable `admin_signing_<keyId>`.

### 2.13 credit_lots

Lot kredit transaksi khusus model pelanggan mitra.

| Kolom | Tipe | Aturan |
|---|---|---|
| id | TEXT | PK UUID |
| lot_id | TEXT | NOT NULL UNIQUE |
| product_id | TEXT | NOT NULL FK products.product_id |
| tenant_id | TEXT | NOT NULL FK tenants.tenant_id |
| granted_quantity | INTEGER | NOT NULL, > 0 |
| received_at | INTEGER | NOT NULL |
| expires_at | INTEGER | NOT NULL |
| source_payment_id_ref | TEXT | nullable FK payments.id |
| status | TEXT | ACTIVE / EXHAUSTED / EXPIRED / REVOKED |
| created_at | INTEGER | NOT NULL |
| updated_at | INTEGER | NOT NULL |

Validasi: expires_at = kebijakan 12 bulan dari received_at untuk lot Laundry mitra parfum; implementasikan penambahan bulan kalender, bukan asumsi 365 hari. Lot kredit hanya untuk model mitra parfum; pelanggan umum Laundry tidak boleh memiliki konsumsi kredit per order.

### 2.14 credit_ledger

Ledger append-only grant, consumption yang terbukti, adjustment, dan reversal.

| Kolom | Tipe | Aturan |
|---|---|---|
| id | TEXT | PK UUID |
| entry_id | TEXT | NOT NULL UNIQUE |
| lot_id_ref | TEXT | NOT NULL FK credit_lots.id |
| tenant_id | TEXT | NOT NULL FK tenants.tenant_id |
| entry_type | TEXT | GRANT / CONSUME / ADJUSTMENT / REVERSAL / EXPIRE |
| quantity_delta | INTEGER | NOT NULL, tidak boleh 0 |
| occurred_at | INTEGER | NOT NULL |
| source_reference | TEXT | nullable |
| evidence_digest | TEXT | nullable |
| evidence_status | TEXT | NOT_REQUIRED / VERIFIED / PENDING / REJECTED |
| note | TEXT | nullable |
| created_at | INTEGER | NOT NULL |

Saldo lot dihitung dari granted_quantity dan seluruh delta ledger yang valid; jangan menjadikan angka saldo editable. FEFO: pilih lot ACTIVE dengan expires_at terdekat, lalu received_at dan id sebagai tie-breaker. Konsumsi harus atomik dan tidak boleh membuat saldo negatif. Konsumsi dari aplikasi Laundry offline hanya dicatat sebagai VERIFIED setelah bukti bertanda tangan/kontrak terverifikasi; jangan percaya request QR biasa.

### 2.15 audit_events

Audit append-only untuk aksi penting.

| Kolom | Tipe | Aturan |
|---|---|---|
| id | TEXT | PK UUID |
| event_id | TEXT | NOT NULL UNIQUE |
| actor_type | TEXT | ADMIN / SYSTEM |
| actor_id | TEXT | nullable |
| action | TEXT | NOT NULL |
| entity_type | TEXT | NOT NULL |
| entity_id | TEXT | nullable |
| outcome | TEXT | SUCCESS / FAILURE |
| reason | TEXT | nullable |
| metadata_json | TEXT | NOT NULL default {} |
| occurred_at | INTEGER | NOT NULL |
| previous_event_digest | TEXT | nullable |
| event_digest | TEXT | NOT NULL |

UI normal tidak menyediakan edit/delete. Digest chaining membantu deteksi perubahan tetapi bukan bukti anti-tamper sempurna jika seluruh database dikuasai penyerang; backup eksternal berkala tetap diperlukan. Jangan catat PIN, password, private key, token, atau data bukti pembayaran lengkap. **Aturan retensi fisik:** baris pada `audit_events` tidak boleh dihapus secara fisik pada kondisi apa pun, termasuk setelah pemulihan perangkat `REVOKED` maupun penghapusan perangkat `REJECTED` (referensi `entity_id` bersifat logis `TEXT` non-FK sehingga audit tetap utuh pasca penghapusan record `REJECTED`).

### 2.16 backup_records

Metadata backup yang dibuat/di-restore.

| Kolom | Tipe | Aturan |
|---|---|---|
| id | TEXT | PK UUID |
| backup_id | TEXT | NOT NULL UNIQUE |
| file_uri | TEXT | nullable |
| schema_version | INTEGER | NOT NULL |
| app_version | TEXT | NOT NULL |
| created_at | INTEGER | NOT NULL |
| file_size | INTEGER | nullable |
| cipher_suite | TEXT | NOT NULL |
| kdf_id | TEXT | NOT NULL |
| salt_base64 | TEXT | NOT NULL |
| integrity_digest | TEXT | NOT NULL |
| status | TEXT | CREATED / EXPORTED / VERIFIED / RESTORED / REJECTED |
| note | TEXT | nullable |

Jangan simpan password backup, derived key, plaintext snapshot, atau private key di tabel `backup_records` maupun backup database `SBADM-BKP`. `integrity_digest` berisi SHA-256 dari keseluruhan file backup terenkripsi yang berhasil diekspor. Backup envelope database (`SBADM-BKP`) dan cadangan kunci terenkripsi (`SBADM-KEY`) memakai AES-256-GCM + Argon2id dengan parameter tetap yang ditetapkan di `docs/02-ARCHITECTURE.md`; file aktual disimpan melalui Storage Access Framework.

### 2.17 admin_security_state

Status keamanan lokal administrator.

| Kolom | Tipe | Aturan |
|---|---|---|
| id | INTEGER | PK, hanya satu row id=1 |
| pin_verifier | TEXT | nullable; verifier salted, bukan PIN plaintext |
| pin_salt | TEXT | nullable |
| failed_attempts | INTEGER | NOT NULL default 0 |
| lockout_until | INTEGER | nullable |
| active_signing_key_id | TEXT | nullable FK signing_keys.key_id |
| administrator_device_status | TEXT | ACTIVE / RECOVERY_REQUIRED / LOCKED |
| last_security_check_at | INTEGER | nullable |
| created_at | INTEGER | NOT NULL |
| updated_at | INTEGER | NOT NULL |

PIN plaintext tidak pernah disimpan. Gunakan verifier yang sesuai dan throttling. Biometrik hanya sebagai convenience gate, bukan pengganti kredensial pemulihan.

## 3. Relasi Utama

- products 1—N tenants.
- products 1—N plans.
- tenants 1—N devices.
- tenants 1—N subscriptions (hanya model subscription).
- plans 1—N plan_entitlements.
- plans 1—N subscriptions.
- tenants 1—N payments.
- payments 1—N payment_allocations.
- devices 1—N license_records.
- `device_binding_history.device_id_ref` menunjuk perangkat asal/objek histori (`ForeignKey.RESTRICT`); `related_device_id_ref` menghubungkan perangkat pengganti pada transfer (`ForeignKey.RESTRICT`).
- `license_records.device_id_ref` menunjuk `devices.id` (`ForeignKey.RESTRICT`), sehingga perangkat yang pernah memiliki lisensi tidak pernah dapat dihapus.
- `subscriptions 1—N license_records`.
- `issuance_requests 0..1—1 license_records` (`issuance_requests.device_id` bertipe `TEXT` logis tanpa FK hapus ke `devices.id`, sehingga jejak request tetap utuh).
- `tenants 1—N credit_lots`.
- `credit_lots 1—N credit_ledger`.
- Seluruh domain utama dapat direferensikan `audit_events` melalui `entity_type`/`entity_id` (tanpa cascade delete; audit bertahan independen jika perangkat `REJECTED` dihapus).
- `signing_keys` direferensikan oleh `license_records.key_id`.

## 4. Pemisahan Model Hak

| Hak | Representasi | Aturan |
|---|---|---|
| Lisensi aplikasi | license_records | Otorisasi instalasi/perangkat |
| Masa aktif SaaS | subscriptions | Pelanggan umum Laundry dan model subscription POS |
| Entitlement fitur | plan_entitlements + snapshot lisensi | Capability per paket |
| Kredit transaksi mitra | credit_lots + credit_ledger | Hanya mitra parfum Laundry; FEFO |
| Poin loyalitas | Di luar ledger lisensi/kredit Admin App | Tidak boleh digabung dengan credit_lots |

Poin loyalitas tetap milik domain operasional Laundry kecuali ada keputusan eksplisit bahwa Admin App harus mengelolanya. Skema ini tidak mengklaim mengelola saldo loyalitas.

## 5. Constraint Lintas Tabel

SQLite tidak dapat mengekspresikan seluruh aturan lintas tabel secara deklaratif; validasi wajib dilakukan dalam domain transaction:
- devices.product_id harus sama dengan tenants.product_id.
- plans.product_id harus sama dengan subscriptions.product_id dan tenants.product_id.
- license_records harus mengikat product, tenant, device, dan subscription/plan yang cocok.
- Credit lot hanya boleh dibuat untuk tenant dengan customer_model=PERFUME_PARTNER_CREDIT. Subscription Laundry hanya berlaku untuk customer_model=STANDARD_SUBSCRIPTION.
- Pelanggan umum Laundry tidak boleh mendapat credit consumption.
- Total payment_allocations tidak melebihi amount pembayaran VERIFIED.
- Saldo credit lot tidak boleh negatif.
- Masa berlaku lot mitra Laundry 12 bulan kalender sejak received_at.
- Sequence lisensi monotonik untuk binding yang sama.
- Idempotency request tidak boleh menghasilkan issuance ganda.
- Adapter DISABLED tidak boleh menerbitkan lisensi.
- Audit event dibuat dalam transaksi yang sama untuk mutasi penting.

## 6. Index Minimum

- tenants(product_id, status)
- tenants(display_name)
- devices(product_id, tenant_id, status)
- plans(product_id, status)
- subscriptions(tenant_id, status)
- subscriptions(product_id, valid_until)
- payments(tenant_id, status)
- payments(paid_at)
- license_records(product_id, tenant_id, device_id_ref, license_sequence)
- issuance_requests(product_id, request_id)
- credit_lots(tenant_id, status, expires_at)
- credit_ledger(lot_id_ref, occurred_at)
- audit_events(occurred_at)
- audit_events(entity_type, entity_id)

## 7. Aturan Migrasi Room

- Database version aktif: **2**.
- Migration `1 → 2` menambahkan `devices.signing_public_key_spki_b64 TEXT NULL`; seluruh perangkat lama tetap valid sebagai record historis tetapi harus menjalani pairing v2 sebelum penerbitan response v2.
- Migration harus mempertahankan seluruh data dan histori; tidak ada destructive migration.
- Setiap perubahan skema berikutnya menaikkan database version.
- Sediakan migration eksplisit dari setiap versi rilis ke versi berikutnya.
- Migration harus mempertahankan data dan histori.
- Dilarang menggunakan fallbackToDestructiveMigration pada build produksi.
- Uji migration dengan database fixture dari versi sebelumnya.
- Tambah kolom wajib dengan default/backfill yang aman.
- Perubahan enum harus backward-compatible dan memiliki mapping.
- Backup mencatat schema_version; restore hanya dilakukan jika versi didukung atau ada migrasi yang teruji.
- Jangan mengubah nama/tipe kolom yang sudah dirilis tanpa migration.
- Tidak ada hard delete pada payment, subscription history, issuance, credit ledger, perangkat non-`REJECTED`, histori perangkat lain, atau audit.

## 8. Aturan Konsistensi dan Kegagalan

Mutasi penting wajib berada dalam satu transaksi:
- Verifikasi pembayaran + payment allocation + audit.
- Aktivasi/perpanjangan subscription + license issuance + sequence + audit.
- Otorisasi/penangguhan/penolakan/pencabutan/pemulihan `REVOKED`/transfer device + binding history + audit.
- Penghapusan perangkat `REJECTED`: validasi status `REJECTED` & bebas relasi lisensi/transfer perangkat lain + pencatatan `audit_events` penghapusan + pembersihan binding history milik perangkat `REJECTED` terkait + delete row `devices` dalam satu transaksi atomik.
- Grant/consume/reversal credit + saldo hasil ledger + audit.
- Recovery state transition + audit.

Jika signing gagal, rollback transaksi issuance. Jika audit gagal untuk mutasi kritis, rollback mutasi. Jangan tampilkan sukses sebelum commit database berhasil.

## 9. Hal yang Masih Pending

- Kontrak QR POS v2 untuk device-bound catalog key envelope ditetapkan pada Addendum P2 di `docs/05-API-CONTRACT.md`; implementasi dan interop test masih menjadi release gate. QR Laundry tetap pending.
- Apakah aplikasi Laundry akan mengirim bukti konsumsi kredit bertanda tangan; format dan mekanisme rekonsiliasi belum tersedia.
- Mekanisme aktivasi/otorisasi model pelanggan pada aplikasi Laundry dan kontrak integrasinya; nilai model bisnisnya sudah ditetapkan.
- Format final key certificate dan algoritma signature.
- Format backup envelope, KDF dan parameter final.
- Apakah metadata bukti pembayaran disimpan sebagai file privat atau referensi eksternal.
- Retensi audit dan batas ukuran database.
- Kebijakan multi-device per paket dan transfer perangkat.

## 10. Kriteria Selesai Fase 2

- Semua sembilan modul MVP memiliki model penyimpanan.
- Product, tenant, dan device terisolasi.
- Payment, subscription, license issuance, credit, dan audit tidak tercampur.
- Kredit mitra Laundry menggunakan lot 12 bulan dan FEFO; pelanggan umum tidak memakai kredit.
- Poin loyalitas terpisah.
- Foreign key, unique constraint, index, transaksi, dan migration rule ditentukan.
- Secret private key dan password tidak disimpan di database.
- Detail kontrak yang belum diketahui ditandai pending, bukan ditebak.


## 2.2-A Siklus Hidup Tenant CLOSED (tanpa perubahan skema)

Kolom `tenants.status` yang sudah ada (`ACTIVE / SUSPENDED / CLOSED`) mencukupi; tidak menambah tabel atau kolom untuk MVP.

- `CLOSED -> ACTIVE` hanya boleh dilakukan oleh use case khusus `ReopenClosedTenant`, bukan oleh `ChangeTenantStatus` umum.
- Operasi wajib berada dalam satu transaksi Room: validasi status saat ini masih CLOSED, validasi identitas tenant tetap konsisten, autentikasi ulang PIN dilakukan sebelum mutasi, update status + updated_at, lalu tulis audit event `TENANT_REOPENED` dengan status sebelum/sesudah dan alasan.
- Audit memakai tabel `audit_events` yang sudah ada; jangan menghapus atau menimpa event penutupan sebelumnya.
- Tidak ada kolom `reopened_at` atau `reopen_reason` baru pada MVP; waktu/alasan/aktor tercatat di audit ledger.
- Kegagalan menulis audit harus membatalkan perubahan status. Jangan melakukan auto-reopen saat resolve QR.
