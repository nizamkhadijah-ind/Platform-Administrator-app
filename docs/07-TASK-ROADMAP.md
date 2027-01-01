# 07 — TASK ROADMAP
# PLATFORM ADMINISTRATOR APP

**Status:** Baseline rencana implementasi — Fase 4  
**Urutan:** Bottom-up, satu task aktif pada satu waktu  
**Aturan:** Setiap task wajib memenuhi prasyarat, target file, dan acceptance criteria. File path adalah target logis; sesuaikan nama package Admin App setelah identitas Android ditetapkan, tanpa mengubah nama domain/tabel.

## 1. Aturan Eksekusi

- Kerjakan berurutan dari T00 sampai T15; jangan melompati prasyarat.
- Setiap task memiliki satu prompt AI Studio tersendiri.
- Jangan mengerjakan task berikutnya sebelum task aktif berstatus [LULUS] dan checkpoint GitHub dibuat.
- Jika kontrak kriptografi POS atau backup belum final, implementasikan interface/validasi non-produksi saja; jangan membuat format tebakan.
- Laundry terdaftar sejak awal tetapi adapter dan rekonsiliasi kredit tetap nonaktif sampai kontrak Laundry diverifikasi.
- Semua test mengacu ke ID pada `docs/08-TEST-CHECKLIST.md`.

## 2. Roadmap

### T00 — Android Project Foundation
**Prasyarat:** Dokumen 01–06 tersedia; identitas applicationId/namespace Admin App telah diputuskan sebelum konfigurasi final.
**Target file:**
- `settings.gradle.kts`
- `build.gradle.kts`
- `gradle/libs.versions.toml` (jika project memakai version catalog)
- `app/build.gradle.kts`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/java/com/sumberbarokah/adminapp/app/MainActivity.kt`
**Acceptance Criteria:**
- Project Kotlin Android dapat sync dan build.
- Compose Material 3 aktif.
- Hilt dan konfigurasi dasar siap.
- Unit test dan instrumented/UI test runner serta dependency minimum tersedia; satu smoke test dapat dijalankan.
- `applicationId` dan `namespace` keduanya persis `com.sumberbarokah.adminapp`.
- Source package path menggunakan `com/sumberbarokah/adminapp/`.
- Tidak memakai applicationId/namespace POS atau Laundry.
- Tidak ada secret dalam konfigurasi.
**Tes:** TC-00.

### T01 — Room Database and Migration Foundation
**Prasyarat:** T00 lulus.
**Target file:**
- `core/database/AppDatabase.kt`
- `core/database/DatabaseModule.kt`
- `data/local/entity/*`
- `data/local/dao/*`
- `core/database/migration/*`
**Acceptance Criteria:**
- Seluruh 17 tabel schema dibuat dengan nama dan kolom sesuai `03-DATABASE-SCHEMA.md`.
- Foreign key, unique constraint, dan index minimum terpasang.
- Type converter enum/timestamp aman.
- Database version dan migration eksplisit disiapkan; destructive migration tidak digunakan.
- Seed awal POS_PARFUM dan LAUNDRY_MANAGEMENT sesuai status adapter.
**Tes:** TC-01.

### T02 — Domain Models, Validation, and Repository Contracts
**Prasyarat:** T01 lulus.
**Target file:**
- `domain/model/*`
- `domain/repository/*`
- `domain/usecase/common/*`
- `data/repository/*`
- `data/local/mapper/*`
**Acceptance Criteria:**
- Domain model dan repository contract mewakili schema tanpa mencampur entity Room ke UI.
- Validasi product/tenant/device dan model pelanggan terpusat di domain.
- Aturan subscription vs credit mitra dan FEFO diuji unit.
- Tidak ada konsumsi kredit untuk STANDARD_SUBSCRIPTION.
- Tidak ada repository/network backend yang tidak diperlukan.
**Tes:** TC-02.

### T03 — Audit Ledger and Transaction Infrastructure
**Prasyarat:** T02 lulus.
**Target file:**
- `domain/service/AuditService.kt`
- `domain/usecase/audit/*`
- `data/local/dao/AuditEventDao.kt`
- `data/repository/AuditRepositoryImpl.kt`
**Acceptance Criteria:**
- Audit event mencatat actor, action, entity, outcome, reason, metadata aman, waktu, digest.
- Mutasi kritis dapat menulis audit dalam transaksi yang sama.
- UI/domain normal tidak menyediakan edit/delete audit.
- Secret dan data sensitif tidak masuk metadata/log.
**Tes:** TC-03.

### T04 — Administrator Bootstrap, App Lock, and Key Security
**Prasyarat:** T03 lulus; kebijakan PIN dan identitas platform tersedia. Root authorization tetap interface-only sampai protokol resminya disetujui.
**Target file:**
- `core/security/SigningService.kt`
- `core/security/AndroidKeystoreSigningService.kt`
- `core/security/AdministratorAuthManager.kt`
- `domain/usecase/security/*`
- `feature/security/*`
- `data/local/dao/AdminSecurityStateDao.kt`
- `data/local/dao/SigningKeyDao.kt`
**Acceptance Criteria:**
- First-run mendeteksi setup belum selesai dan menjalankan bootstrap administrator satu kali.
- Setup PIN memiliki konfirmasi; PIN verifier salted disimpan sesuai schema, bukan PIN plaintext.
- App Lock tampil pada pembukaan ulang; PIN salah memicu throttling/lockout.
- Ubah PIN memerlukan autentikasi ulang; lupa PIN tidak memiliki bypass lokal dan hanya diarahkan ke recovery resmi.
- Biometrik opsional dan tidak menggantikan Root-authorized recovery.
- `SigningService` tidak mengekspos private key bytes; identitas `key_id` deterministik (`adm-` + 12 karakter pertama SHA-256 hex lowercase dari SPKI); private key Admin recoverable disimpan terenkripsi lokal (AES-256-GCM dengan kunci pembungkus Android Keystore) di internal app storage (`RecoverableSigningKeyStore`).
- Metadata publik disimpan di `signing_keys`; private key plaintext tidak masuk Room/DataStore/SharedPreferences/backup database `SBADM-BKP`. Satu-satunya jalur ekspor private key adalah file cadangan kunci terenkripsi `SBADM-KEY` (Argon2id + AES-256-GCM) melalui SAF.
- Kunci legacy non-exportable (`admin_signing_*`) tetap dipertahankan tanpa penghapusan/migrasi diam-diam dan ditandai belum memiliki cadangan yang dapat dipulihkan.
- Root authorization tetap interface/pending sampai kontrak resmi tersedia; jangan membuat recovery produksi palsu.
- Tidak ada debug/fake signing key pada release.
**Tes:** TC-04.

### T05 — Product Registry
**Prasyarat:** T04 lulus.
**Target file:**
- `domain/usecase/product/*`
- `feature/products/*`
- `data/local/dao/ProductDao.kt`
- `data/repository/ProductRepositoryImpl.kt`
**Acceptance Criteria:**
- Create, list, detail, update metadata, activate/deactivate tersedia.
- product_id unik dan immutable setelah histori terkait ada.
- Perubahan metadata/status mencatat alasan bila relevan dan audit before/after.
- Seed POS_PARFUM dan LAUNDRY_MANAGEMENT benar.
- Laundry terlihat DISABLED_PENDING_CONTRACT dan tidak dapat dipakai QR.
- Status integrasi dibedakan dari status aktif produk.
**Tes:** TC-05.

### T06 — Tenant Registry
**Prasyarat:** T05 lulus.
**Target file:**
- `domain/usecase/tenant/*`
- `feature/tenants/*`
- `data/local/dao/TenantDao.kt`
- `data/repository/TenantRepositoryImpl.kt`
**Acceptance Criteria:**
- List/detail/update status tenant tersedia.
- Repository dan use case CreateOrResolveTenantFromProductRequest disiapkan dengan input domain tervalidasi; tenant_id tidak pernah dibuat atau diketik bebas oleh Admin App.
- Pada T06, entry point create/resolve belum diekspos sebagai form UI dan hanya boleh dipanggil oleh alur QR setelah parser/validator tersedia pada T12.
- Perubahan status/identitas tenant dicatat pada audit dengan before/after yang aman.
- Tenant selalu terkait satu product_id.
- tenant_id berasal dari aplikasi produk (POS/Zamira), berupa UUID stabil; Admin App tidak membuat atau mengganti nilai tersebut.
- Admin App membuat centralBusinessId internal (tenants.id) terpisah dan mengembalikannya sebagai referensi registry pusat.
- Tenant dibuat/di-resolve hanya dari QR Request yang lolos validasi; UI tidak menyediakan input bebas untuk tenant_id.
- Resolve idempotent untuk product_id + tenant_id; konflik product/model ditolak dan diaudit.
- customer_model divalidasi untuk produk.
- Laundry STANDARD_SUBSCRIPTION dan PERFUME_PARTNER_CREDIT tampil dengan alur hak yang berbeda.
- Tenant lintas produk tidak otomatis digabung.
**Tes:** TC-06.

### T07 — Device Registry, Transfer, and Binding History
**Prasyarat:** T06 lulus.
**Target file:**
- `domain/usecase/device/*`
- `feature/devices/*`
- `data/local/dao/DeviceDao.kt`
- `data/local/dao/DeviceBindingHistoryDao.kt`
**Acceptance Criteria:**
- Register/resolve, list, detail, authorize, suspend, revoke, dan transfer perangkat tersedia.
- Transfer memeriksa status source, identitas target, tenant/product binding, serta max_devices/entitlement.
- Transfer atomik: source dicabut, target didaftarkan/diotorisasi, history kedua sisi dan audit dibuat; kegagalan membatalkan seluruh perubahan.
- Binding history menyimpan related_device_id_ref untuk menghubungkan perangkat pengganti.
- Tidak ada dua perangkat aktif akibat transfer parsial; source lama ditolak pada request berikutnya.
- Revoke/suspend/transfer memerlukan alasan, autentikasi ulang, history, dan audit.
- Restore database tidak otomatis mengotorisasi device baru.
**Tes:** TC-07.

#### T07-A — Penyempurnaan Device Registry: Pemulihan Perangkat REVOKED & Penghapusan Perangkat REJECTED
**Prasyarat:** T07 lulus dan implementasi dasar Device Registry tetap dipertahankan (tidak dibangun ulang); T03 Audit Ledger dan T04 PIN re-authentication aktif; kontrak pada `docs/03-DATABASE-SCHEMA.md` dan `docs/05-API-CONTRACT.md` disepakati.
**Target file:**
- `data/local/entity/DatabaseEnums.kt` & `domain/model/DomainEnums.kt` (penambahan enum backward-compatible `DeviceStatus.REJECTED`, `DeviceBindingAction.REJECTED`, `DeviceBindingAction.REACTIVATED`)
- `data/local/dao/DeviceDao.kt`, `data/local/dao/DeviceBindingHistoryDao.kt`, `data/local/dao/LicenseRecordDao.kt`
- `domain/repository/DeviceRepository.kt` & `data/repository/DeviceRepositoryImpl.kt`
- `domain/usecase/device/DeviceRegistryUseCases.kt`, `domain/usecase/device/DeviceRegistryPolicy.kt`, `domain/usecase/device/DeviceAuditActions.kt`
- `feature/devices/DevicesUiState.kt`, `feature/devices/DevicesViewModel.kt`, `feature/devices/DevicesScreen.kt`, `feature/devices/DeviceDetailPane.kt`, `feature/devices/DeviceDialogs.kt`, `feature/devices/DeviceBadges.kt`
- `app/src/main/res/values/strings.xml`
- Unit test & Robolectric UI test Device Registry (`DeviceRegistryUnitTest.kt`, test UI perangkat)
**Acceptance Criteria:**
- Perangkat `REVOKED` dapat dipulihkan melalui UI Device Registry tanpa membutuhkan QR Request/Response baru.
- Pemulihan mempertahankan `device_id`, fingerprint / `signing_public_key_spki_b64`, `product_id`, `tenant_id`, serta binding lama (`devices.id`) tetap sama.
- Pemulihan wajib memvalidasi kelayakan identitas, binding aktif produk/tenant, serta kelayakan lisensi/langganan dan kuota `max_devices` sebelum commit; jika tidak memenuhi syarat, pemulihan ditolak fail-closed tanpa mengubah status `REVOKED`.
- Pemulihan meminta alasan dan re-auth PIN, lalu mencatat `device_binding_history` (`REACTIVATED`) dan `audit_events` (`DEVICE_RECOVERED`) dalam satu transaksi atomik tanpa menghapus riwayat revoke sebelumnya.
- Perangkat `PENDING` yang belum memiliki lisensi dapat ditandai `REJECTED` dengan alasan, re-auth PIN, `device_binding_history`, dan audit.
- Perangkat berstatus `REJECTED` dapat dihapus melalui UI dengan dialog konfirmasi eksplisit, alasan, dan re-auth PIN; perangkat berstatus selain `REJECTED` atau yang masih berelasi dengan `license_records`/transfer perangkat lain ditolak.
- Setelah perangkat `REJECTED` dihapus, perangkat dengan identitas instalasi (`device_id`) yang sama boleh mengajukan pendaftaran baru (`PENDING`) melalui QR Request.
- Penghapusan perangkat `REJECTED` tidak menghapus data `tenants`, transaksi/pembayaran, `license_records`, histori perangkat lain, ataupun catatan `audit_events` secara fisik; event audit penghapusan (`DEVICE_DELETED`) tercatat permanen.
- State UI tombol aksi kontekstual, dialog konfirmasi, loading/disabled saat submit, error validasi/operasional, dan empty state pasca penghapusan tertangani sesuai `docs/04-UI-UX-DESIGN.md`.
**Tes:** TC-07 (termasuk TC-07A).

### T08 — Plans, Entitlements, and Subscription Lifecycle
**Prasyarat:** T06 lulus; T03 audit tersedia.
**Target file:**
- `domain/usecase/plan/*`
- `domain/usecase/subscription/*`
- `feature/plans/*`
- `feature/subscriptions/*`
- DAO/repository plans, plan_entitlements, subscriptions
**Acceptance Criteria:**
- CRUD paket dan entitlement sesuai schema; perubahan harga/durasi/grace/max_devices/entitlement dicatat before/after di audit; paket yang sudah dipakai hanya dinonaktifkan, bukan dihapus.
- Subscription hanya untuk tenant model subscription.
- Laundry pelanggan umum memakai subscription SaaS; Laundry mitra parfum ditolak untuk aktivasi subscription.
- Lifecycle PENDING/TRIAL/ACTIVE/GRACE/EXPIRED/SUSPENDED/CANCELLED berjalan sesuai kebijakan produk.
- Demo/grace/durasi dikonfigurasi per produk; tidak hardcode nilai POS.
- Perpanjangan sebelum expiry menambah dari valid_until; setelah expiry mulai dari waktu aktivasi baru; command idempotent.
- Plan change menampilkan dampak/tanggal sebelum commit, mencatat histori before/after melalui audit, dan tidak mengubah snapshot lisensi historis.
- Evaluasi expiry/grace idempotent; status tidak bergantung pada dashboard semata.
**Tes:** TC-08.

### T09 — Manual Payment and Allocation
**Prasyarat:** T08 lulus; T03 audit tersedia.
**Target file:**
- `domain/usecase/payment/*`
- `feature/payments/*`
- `data/local/dao/PaymentDao.kt`
- `data/local/dao/PaymentAllocationDao.kt`
**Acceptance Criteria:**
- Catat pembayaran, lampirkan bukti privat, verify/reject dengan autentikasi ulang.
- Payment belum verified tidak dapat dialokasikan untuk aktivasi berbayar.
- Alokasi tidak melebihi pembayaran VERIFIED.
- Payment dan issuance tetap entitas terpisah.
- Verify/reject + audit atomik dan idempotent; alokasi pembayaran diverifikasi terhadap amount VERIFIED dan setiap alokasi memiliki audit reference/event.
**Tes:** TC-09.

### T10 — Credit Lots and Ledger for Partner Model
**Prasyarat:** T06 dan T09 lulus; kebijakan credit lot tercatat.
**Target file:**
- `domain/usecase/credit/*`
- `feature/credits/*`
- `data/local/dao/CreditLotDao.kt`
- `data/local/dao/CreditLedgerDao.kt`
**Acceptance Criteria:**
- Grant lot hanya untuk PERFUME_PARTNER_CREDIT.
- Laundry mitra: expiry 12 bulan kalender dari received_at.
- Konsumsi ledger menggunakan FEFO, idempotency, saldo tidak negatif.
- STANDARD_SUBSCRIPTION tidak memiliki kontrol atau konsumsi kredit.
- Rekonsiliasi bukti konsumsi Laundry tetap disabled/TERHALANG sampai kontrak bukti bertanda tangan diverifikasi.
- Grant/adjust/reversal/expire memiliki reason, audit, dan idempotency sesuai sumber transaksi.
- Tidak mengelola poin loyalitas.
**Tes:** TC-10.

### T11 — Shared License Core and POS Adapter Boundary
**Prasyarat:** T04, T05, T06, T07, T08, T09 lulus; kontrak aktual POS dan keputusan algoritma/canonicalization telah diverifikasi sebelum signing produksi.
**Target file:**
- `domain/service/LicenseCore.kt`
- `domain/usecase/license/*`
- `core/qr/adapter/ProductAdapter.kt`
- `core/qr/adapter/PosParfumAdapter.kt`
- `core/qr/adapter/LaundryAdapter.kt` (disabled stub only)
- `data/local/dao/LicenseRecordDao.kt`
- `data/local/dao/IssuanceRequestDao.kt`
**Acceptance Criteria:**
- License binding mengikat product, tenant, device, plan/entitlement snapshot, expiry, sequence, key_id, contract/schema version.
- Eligibility dicek ulang dalam transaksi: tenant/product/device aktif, subscription/demo/grace sesuai kebijakan, payment VERIFIED bila berbayar, adapter enabled, batas perangkat, dan key signing aktif.
- Sequence monotonik per binding dan request idempotent; retry mengembalikan hasil yang sama.
- Operasi issuance, request/idempotency, license record, audit atomik.
- Plan/entitlement change hanya memengaruhi issuance baru; snapshot lama immutable.
- Signing failure atau audit/commit failure rollback dan tidak menghasilkan QR sukses.
- Suspend/revoke lisensi memiliki alasan, autentikasi ulang, audit, dan status history yang dapat ditelusuri.
- POS adapter tidak diaktifkan untuk produksi tanpa kontrak byte/signature dan provisioning trusted SPKI public key POS yang terverifikasi (`VerifiedPosTrustedKeyProvisioningGate` + `PosActivationPrerequisites`).
- Pada milestone M7-04B/C dan perbaikan audit end-to-end: `PosQrResponseCodec` (`POSQR-RES|v1|` tanpa plaintext `catalog_key_b64`), `PosCatalogKeyEnvelopeCodec` (`POSQR-RES|v2|` terenkripsi), `SigningService.signPosCanonicalResponse` (`SHA256withECDSA` DER + X.509 SPKI), `BindPosTenantAndDeviceFromQrUseCase` (strict `POSQR-REQ|v2|` + audit mismatch key perangkat), `IssuePosQrResponseUseCase` (digest 17 field v2 konsisten dengan `PosParfumAdapter` + rekonstruksi `catalogEnvelope` pada retry), serta `VerifiedPosTrustedKeyProvisioningGate` (attestation publik persisten + self-test) telah diimplementasikan fail-closed.
- **Status pemeriksaan lintas repository:** source RELEASE POS telah diperiksa dan pin `adm-5633038704d0` cocok dengan identitas yang dikonfigurasi pada Admin App. Ini menyelesaikan verifikasi statis identitas public key, bukan pengujian QR end-to-end. `POS_PARFUM` tetap tidak boleh dinyatakan siap produksi sebelum pengujian QR Request/Response pada APK RELEASE dan seluruh prasyarat adapter lulus.
- Laundry adapter tetap disabled (`DISABLED_PENDING_CONTRACT`); tidak ada issuance Laundry.
**Tes:** TC-11.

### T12 — QR Issuer UI and Camera Flow
**Prasyarat:** T11 lulus untuk mode yang kontraknya telah diverifikasi; izin kamera dan adapter status tersedia.
**Target file:**
- `feature/qrissuer/*`
- `core/qr/QrParser.kt`
- `core/qr/CameraScanner.kt`
- `core/qr/adapter/*`
**Acceptance Criteria:**
- Scan QR offline dan parse defensif.
- Ringkasan produk/tenant/device/challenge/status tampil sebelum keputusan.
- Request expired/replay/malformed/binding mismatch ditolak.
- Adapter nonaktif menampilkan status dan tidak menawarkan penerbitan.
- UI memisahkan secara eksplisit 6 status: (1) validitas QR Request, (2) status integrasi produk, (3) registrasi/resolve tenant, (4) binding perangkat, (5) kesiapan penerbitan QR Response, dan (6) hasil signing & penyimpanan issuance; "QR valid" tidak boleh tampil seolah aktivasi selesai.
- Untuk `POS_PARFUM` yang valid (M7-04C & M7-04B), UI menampilkan status binding tenant (`centralBusinessId` vs `tenant_id` POS), registrasi/resolve tenant + binding perangkat tanpa input bebas `tenant_id`/`device_id`, otorisasi perangkat `PENDING` via re-autentikasi PIN sesuai kuota `max_devices`, serta QR Response bitmap (`QrCodeBitmapEncoder`) dan wire yang dapat disalin hanya setelah gerbang fail-closed, re-autentikasi PIN, signing, dan commit atomik berhasil.
- QR Response hanya tampil setelah transaksi dan signing berhasil.
- Kamera tidak tersedia/izin ditolak memiliki fallback error yang jelas.
**Tes:** TC-12.

### T13 — License Management, Audit UI, and Dashboard
**Prasyarat:** T03, T08, dan T11 lulus untuk core/interface yang tersedia. T13 tidak menunggu QR UI produksi (T12) karena Audit UI, Dashboard, dan License Management dapat dibangun dari data lokal; integrasi QR tetap mengikuti gate kontrak tersendiri.
**Target file:**
- `feature/licenses/*`
- `feature/audit/*`
- `feature/dashboard/*`
- `domain/usecase/audit/QueryAuditEvents.kt` (gunakan kontrak T03; jangan membuat service audit kedua)
- DAO/repository license, audit query, dan dashboard query
**Acceptance Criteria:**
- Daftar/detail histori license menampilkan status, sequence, expiry, key_id, binding, dan entitlement snapshot.
- Suspend/revoke sesuai kebijakan, alasan, autentikasi ulang, audit; perubahan status dan issuance lama tetap dapat ditelusuri.
- Halaman Audit menyediakan pencarian teks lokal, filter entity/action/outcome/rentang waktu, pagination, detail event, serta tampilan before/after dari metadata aman.
- Audit UI read-only: tidak ada edit/delete; secret dan data sensitif tidak ditampilkan.
- Beranda (`DashboardScreen`) menghitung data dari database lokal, menampilkan `"Data tersimpan di perangkat"`, tidak mengarang status sinkronisasi, dan mengikuti urutan ringkas: Header Beranda, Informasi penyimpanan lokal, Ringkasan Registrasi (`Produk`, `Usaha Terdaftar`, `Perangkat`), `Perlu Perhatian` (4 item yang membutuhkan tindakan admin: aktivasi menunggu diproses, pembayaran menunggu verifikasi, langganan bermasalah, lisensi ditangguhkan), `Aktivitas Terbaru` (maks. 3 item aktual + `Lihat Semua`), dan `Akses Cepat` (`Aktivasi`, `Produk`).
- Rincian status lengkap dipindahkan dari Beranda ke masing-masing modul (`Manajemen Lisensi`, `Kelola Langganan`, `Pembayaran & Alokasi`, `Kredit Mitra`) tanpa menghapus data, query, atau fitur yang sudah ada.
- Navigasi adaptif permanen memakai Bottom Navigation (`< 840.dp`) dan Navigation Rail (`>= 840.dp`) dengan 5 menu (`Beranda`, `Aktivasi`, `Data Induk`, `Langganan`, `Lainnya`) yang tetap terlihat pada halaman utama, subkategori, daftar, detail, dan formulir (kecuali layar kunci/autentikasi); indikator tab aktif mengikuti kategori induk halaman yang sedang dibuka.
- Seluruh label status di lapisan presentasi memakai bahasa Indonesia sesuai `docs/04-UI-UX-DESIGN.md` (ikon + teks, bukan warna saja) tanpa mengubah enum internal, database, atau kontrak API.
- Histori issuance tidak dapat diedit/dihapus dari UI.
- State loading awal, refresh berlangsung, empty, data tersedia, dan error/kegagalan database pada Beranda, Audit, dan License ditangani.
**Tes:** TC-13.

### T14 — Backup, Restore, and Administrator Recovery
**Prasyarat:** T01–T13 lulus; kontrak backup cryptography/envelope pada bagian 2.14A telah diputuskan. Library Argon2id harus diverifikasi kompatibilitasnya; Root authorization produksi tetap terhalang sampai format resmi dan Root public key tepercaya tersedia.
**Target file:**
- `core/backup/BackupManager.kt`
- `core/backup/BackupEnvelope.kt`
- `domain/usecase/backup/*`
- `feature/backup/*`
- `data/local/dao/BackupRecordDao.kt`
**Acceptance Criteria:**
- Backup terenkripsi AES-256-GCM; Argon2id 19 MiB / 2 iterations / parallelism 1 / 32-byte output; salt 16 byte, nonce 12 byte, tag 16 byte.
- Envelope berversi memakai magic `SBADM-BKP`, header maksimum 4 KiB, file maksimum 512 MiB, seluruh header diautentikasi sebagai AAD; parameter tidak sesuai ditolak.
- Backup diekspor via SAF dan dapat dipindahkan antarperangkat; password/derived key tidak disimpan/log.
- Snapshot database konsisten terhadap transaksi aktif dan WAL.
- Validasi GCM, schema/app compatibility, SQLite `integrity_check`, dan `foreign_key_check` selesai sebelum database aktif disentuh.
- Restore memakai maintenance mode, rollback copy, swap/reopen verification; file gagal tidak merusak database aktif.
- Keystore private key legacy tidak dianggap pulih dari backup database `SBADM-BKP`; identitas signing key recoverable dapat dicadangkan dan dipulihkan melalui file terenkripsi terpisah `SBADM-KEY` (Argon2id + AES-256-GCM, challenge sign/verify, pencocokan fingerprint & `key_id`, reauth PIN, konfirmasi eksplisit penggantian key aktif).
- Perangkat baru tanpa cadangan kunci lama membuat key baru dan wajib Root authorization terverifikasi; jika Root public key/protokol belum tersedia, recovery lintas perangkat fail-closed.
- Pemilik wajib menonaktifkan perangkat lama secara operasional sebelum perangkat baru diaktifkan; UI menjelaskan bahwa pencabutan teknis perangkat lama yang offline tidak dapat dijamin.
**Tes:** TC-14, TC-14A, TC-14B.

### T15 — Final Hardening, End-to-End, and Release Candidate
**Prasyarat:** T00–T14 lulus; semua kontrak produksi yang diperlukan sudah diverifikasi.
**Target file:**
- File terkait seluruh modul untuk perbaikan Blocker/Critical saja.
- `app/build.gradle.kts`, manifest, proguard/release config bila diperlukan.
- Test source sets.
**Acceptance Criteria:**
- Seluruh checklist 08 lulus atau setiap pengecualian dinyatakan eksplisit dan disetujui.
- Release build tidak memakai debug key/mock adapter.
- Tidak ada secret dalam artefak/repository.
- Offline flow, database migration, security, QR, dan backup/recovery diuji.
- Identitas aplikasi, versioning, dan signing release tervalidasi.
**Tes:** TC-15.


## 2.14A. Keputusan Keamanan T14 yang Mengikat

T14 menggunakan keputusan berikut:
- AES-256-GCM; Argon2id memory 19 MiB, iterations 2, parallelism 1, output 32 byte; salt 16 byte; nonce 12 byte; tag 16 byte.
- Envelope binary berversi dengan magic `SBADM-BKP`; header maksimum 4 KiB; file maksimum 512 MiB; seluruh header menjadi GCM AAD. Parameter KDF selain nilai tetap ditolak.
- Library Argon2id harus terpelihara dan kompatibel dengan Gradle/minSdk proyek. Pilih versi hanya setelah inspeksi konfigurasi; jika tidak tersedia/kompatibel, tandai [TERHALANG], jangan ganti algoritma/parameter.
- Snapshot harus konsisten terhadap transaksi dan WAL.
- Restore wajib decrypt ke file sementara, cek schema/app compatibility, SQLite `integrity_check` dan `foreign_key_check`, kemudian maintenance mode + rollback copy + swap/reopen verification.
- Password/derived key/plaintext sementara tidak disimpan/log; private key tidak masuk backup database `SBADM-BKP` dan hanya keluar perangkat dalam payload terenkripsi `SBADM-KEY`.
- Recovery perangkat baru tanpa cadangan kunci lama membuat key baru dan membutuhkan Root authorization yang mengikat device identity, public-key fingerprint, authorization ID, expiry, serta anti-replay. Root public key/protokol belum tersedia berarti recovery lintas perangkat tetap [TERHALANG] dan fail-closed.
- Pemilik wajib menyatakan perangkat lama tidak digunakan lagi dan menonaktifkannya secara operasional sebelum perangkat baru diaktifkan.
- Batasan: sistem offline tidak dapat menjamin pencabutan teknis perangkat lama yang terputus. Acceptance hanya dapat menyatakan prosedur operasional dan penjelasan UI, bukan jaminan teknis dua perangkat tidak pernah aktif bersamaan.


## 3. Definition of Done per Task

- Semua acceptance criteria task terpenuhi.
- Build dan tes relevan benar-benar dijalankan.
- Tidak ada Blocker/Critical terbuka.
- Tidak ada perubahan di luar scope tanpa persetujuan.
- Laporan hasil dan daftar file berubah tersedia.
- Setelah [LULUS], buat Git checkpoint sebelum task berikutnya.

## 4. Batas Implementasi yang Masih Menunggu Keputusan

Task dapat membangun fondasi/interface, tetapi tidak boleh mengaktifkan fungsi produksi yang bergantung pada:
- Provisioning trusted public key X.509 SPKI ke POS (`PosTrustedKeyProvisioningGate`), aktivasi adapter `POS_PARFUM` produksi, dan key rotation POS.
- Root authorization certificate/protocol.
- Kontrak QR dan signed credit evidence Laundry.
- Library Argon2id Android/JVM yang kompatibel dengan Gradle/minSdk.
- Identitas Android Admin App (telah ditetapkan: `com.sumberbarokah.adminapp`).
- Kebijakan produk Laundry untuk demo/grace/expiry dan batas perangkat.

Jika prasyarat tersebut belum tersedia, tandai bagian terkait [TERHALANG], jangan mengganti dengan asumsi atau fake key.


## 5. Pemetaan Task ke Tabel Kanonis

Pemetaan ini mengikat target implementasi ke nama tabel/kolom di `03-DATABASE-SCHEMA.md`; DAO/entity tidak boleh membuat variasi nama.

| Task | Tabel yang menjadi tanggung jawab utama |
|---|---|
| T01 | `products`, `tenants`, `devices`, `device_binding_history`, `plans`, `plan_entitlements`, `subscriptions`, `payments`, `payment_allocations`, `license_records`, `issuance_requests`, `signing_keys`, `credit_lots`, `credit_ledger`, `audit_events`, `backup_records`, `admin_security_state` |
| T03 | `audit_events` |
| T04 | `admin_security_state`, `signing_keys` |
| T05 | `products` |
| T06 | `tenants` |
| T07 | `devices`, `device_binding_history` |
| T08 | `plans`, `plan_entitlements`, `subscriptions` |
| T09 | `payments`, `payment_allocations` |
| T10 | `credit_lots`, `credit_ledger` |
| T11 | `license_records`, `issuance_requests`, `signing_keys`, `audit_events` |
| T12 | Membaca `products`, `tenants`, `devices`, `issuance_requests`; tidak membuat tabel baru |
| T13 | Membaca `license_records`, `audit_events` dan query ringkasan tabel terkait; UI audit memakai `QueryAuditEvents` dari T03 |
| T14 | `backup_records`, `admin_security_state` serta seluruh tabel yang diekspor/dipulihkan |
| T15 | Tidak menambah tabel; verifikasi seluruh schema dan migrasi |

Seluruh kolom yang digunakan harus memakai ejaan dan tipe persis dari schema. API camelCase dipetakan sesuai bagian 11 pada `05-API-CONTRACT.md`. Tidak ada tabel/kolom implisit baru yang boleh dibuat oleh implementasi.

## P2 — POS Catalog Key Device-Bound Provisioning (Release Gate)

**Status:** [TERHALANG IMPLEMENTASI] — wajib selesai sebelum secret katalog produksi dibuat dan POS Release APK dinyatakan siap.
**Prasyarat:**
- T11 QR issuer dan T15 release hardening sudah LULUS.
- Addendum P2 pada `docs/05-API-CONTRACT.md` dan kolom perangkat pada `docs/03-DATABASE-SCHEMA.md` menjadi kontrak.
- Tidak mengubah adapter Laundry.

**Target file utama:**
- QR parser/model/codec POS request v2 dan response v2.
- `DeviceEntity`, DAO/repository/mapper, Room database migration dan schema export.
- POS device identity/proof-of-possession Android Keystore.
- Admin QR parser, POS adapter, issuance/envelope builder, SigningService integration, pairing approval UI/ViewModel.
- Unit test codec/crypto, Room migration, issuance transaction, dan instrumentation test pairing.

**Acceptance Criteria:**
- POS membuat ECDSA identity non-exportable dan ECDH request key pair non-exportable; request ditandatangani dan menyertakan SPKI/fingerprint.
- Admin menampilkan pairing code dan hanya mengikat key setelah operator mengonfirmasi kode cocok dengan layar POS.
- Request berikutnya wajib membuktikan possession dan memakai fingerprint terikat; key mismatch ditolak.
- AES-256 catalog key dibungkus dengan ECDH P-256 + HKDF-SHA256 + AES-256-GCM; AAD mengikat product/tenant/device/request/challenge/catalog version/asset hash/device fingerprint.
- Admin menandatangani seluruh envelope; POS memverifikasi signature dan membuka envelope hanya pada perangkat pemilik private key.
- Tidak ada plaintext catalog key di QR, source, APK, database biasa, atau log.
- Migrasi Room non-destructive; schema export dan migration test lulus.
- Wrong-device, altered key, altered AAD, ciphertext/tag tampering, replay, expiry, invalid signature, pairing mismatch, dan retry idempotency diuji.
- Secret `CENTRAL_CATALOG_PRODUCTION_KEY_B64` belum dibuat/dipasang sebelum seluruh acceptance di kedua repo lulus.

## P2-A — Tanam Kunci Katalog pada APK Administrator

**Prasyarat:** Admin P2 device-binding dan POS envelope unwrap telah tersedia; kontrak kriptografi P2 v2 sudah diterapkan.
**Target file:** konfigurasi Gradle/build type Administrator; workflow GitHub Actions Administrator; provider kunci katalog tertanam; issuer envelope; unit/instrumentation tests.
**Acceptance Criteria:**
- Build Release Administrator mensyaratkan secret Actions `ADMIN_CATALOG_PRODUCTION_KEY_B64` valid Base64 dengan hasil tepat 32 byte; build gagal tertutup jika hilang/tidak valid.
- Nilai kunci ditanam hanya pada APK Administrator melalui generated build input; tidak masuk Git, source statis, log, BuildConfig yang tercetak, atau artifact perantara yang diunggah.
- APK Administrator dapat menggunakan kunci untuk membuat envelope ECDH P-256 + HKDF-SHA256 + AES-256-GCM bagi perangkat POS yang telah terautentikasi.
- QR tidak pernah memuat kunci plaintext; POS tetap membuka envelope hanya pada perangkat yang memiliki request private key yang cocok.
- Tidak ada kunci katalog plaintext di Room, DataStore, SharedPreferences, backup, atau log.
- Test memastikan kunci hilang/salah panjang, fingerprint katalog tidak cocok, metadata salah, GCM tampering, wrong-device, replay, dan expiry ditolak.
- Dokumentasi menyatakan eksplisit risiko ekstraksi kunci dari APK Administrator diterima untuk MVP; jangan mengklaim kunci tidak dapat diekstrak.
- Tidak ada import provisioning envelope, provisioning key pair Admin, atau artifact provisioning.


## P2-C — Unified Activation + Central Catalog Response (Lintas Aplikasi)

**Prasyarat:** P2-A sinkronisasi kunci build LULUS; kontrak P2-B device-bound ECDH/signature tersedia; APK Administrator Release terpasang; kontrak P2-C pada kedua repository selaras.

**Target file:** QR request/response adapter POS, activation/issuance use case Admin, catalog envelope crypto/provider, verifier/decryptor POS, repository transaksi aktivasi/katalog, dependency injection, serta unit/interoperability tests. Temukan path aktual sebelum mengubah; jangan membuat codec/provider paralel.

**Target:** Satu QR request POS → satu scan Admin → satu QR response Admin → satu scan POS. Response membawa hasil aktivasi dan envelope katalog jika entitlement valid.

**Acceptance Criteria:**
- Request v2 memuat stable device signing identity, ephemeral ECDH request public key, proof-of-possession, challenge, dan pairing code.
- Admin memvalidasi signature, product/tenant/device, challenge, expiry, replay; pairing mismatch membatalkan proses tanpa binding.
- Jika entitlement CENTRAL_CATALOG aktif, response v2 memuat claim aktivasi dan encrypted catalog key envelope. Jika tidak entitled, response v1 tanpa envelope dan tanpa plaintext key.
- Envelope memakai ECDH P-256 + HKDF-SHA256 + AES-256-GCM serta AAD/field order kontrak.
- Signature Admin mencakup seluruh canonical response.
- POS memverifikasi seluruh claim/envelope sebelum commit; aktivasi + key application atomik bila katalog diwajibkan.
- POS hanya menerima response v1 untuk request v2 bila entitlement katalog tidak aktif; entitlement aktif wajib response v2 dengan envelope valid.
- Tidak ada QR katalog terpisah, import file, provisioning artifact, plaintext catalog_key_b64, fallback plaintext, atau scan tambahan.
- Wrong device, replay, pairing mismatch, tampering, expiry, signature invalid, dan key/fingerprint/hash/version mismatch ditolak fail-closed.
- Retry request yang sama mengembalikan canonical response/signature tersimpan yang sama; tidak menggandakan durasi langganan atau sequence. Laundry tetap DISABLED_PENDING_CONTRACT.
- Build, unit, dan interoperability tests kedua aplikasi lulus. E2E fisik belum dinyatakan lulus sebelum uji dua perangkat.


#### T06-A — Pemulihan Tenant CLOSED
**Prasyarat:** T06 lulus; T03 Audit Ledger dan T04 PIN re-authentication aktif; skema audit dan kontrak pada dokumen 03/05 tersedia. Tidak membangun ulang Tenant Registry.
**Target file:**
- `domain/usecase/tenant/TenantRegistryUseCases.kt` atau use case khusus tenant yang sudah ada
- `domain/model/DomainEnums.kt` dan model error bila perlu untuk `TENANT_CLOSED`
- `feature/tenants/*` (ViewModel, detail tenant, dialog pemulihan)
- repository/DAO tenant hanya jika query/update yang diperlukan belum tersedia
- string resource Indonesia dan unit/UI tests tenant
**Acceptance Criteria:**
- Tenant CLOSED ditolak oleh QR inspect dan proses QR binding dengan error `TENANT_CLOSED`; tidak ada mutasi otomatis.
- Admin dapat menjalankan aksi khusus Buka Kembali Tenant dengan alasan wajib dan PIN re-auth.
- Hanya transisi CLOSED -> ACTIVE yang diperbolehkan melalui use case khusus; guard ChangeTenantStatus umum tetap berlaku.
- tenant_id, centralBusinessId, product_id, customer_model, dan identitas tenant tidak berubah.
- Status update dan audit `TENANT_REOPENED` atomik; kegagalan audit membatalkan perubahan; histori CLOSED tetap tersedia.
- Daftar, detail, filter, dan laporan menampilkan CLOSED sebagai `Ditutup`.
- Setelah dibuka, QR dapat mendaftarkan perangkat baru sebagai PENDING hanya jika validasi binding, kunci, lisensi, entitlement, dan kuota lolos.
**Tes:** TC-06A.
