# 02 — SYSTEM ARCHITECTURE
# PLATFORM ADMINISTRATOR APP

**Status:** Baseline arsitektur — Fase 2  
**Platform:** Android, offline-first  
**Repository:** nizamkhadijah-ind/Platform-Administrator-app

## 1. Tujuan dan Batas

Admin App adalah aplikasi Android privat untuk satu administrator dan satu perangkat utama pada MVP. Aplikasi mengelola data platform lokal, menerbitkan otorisasi/lisensi bertanda tangan, serta bertukar data dengan aplikasi produk melalui QR.

Tidak ada backend wajib, akun cloud, atau sinkronisasi otomatis pada MVP. Database Admin App bukan database operasional POS/Laundry.

## 2. Tech Stack

| Area | Pilihan | Aturan |
|---|---|---|
| Bahasa | Kotlin | Bahasa utama |
| UI | Jetpack Compose + Material 3 | Satu design system |
| Arsitektur | MVVM + Repository | Use case untuk aturan bisnis |
| DI | Hilt | Hindari service locator buatan sendiri |
| Database | Room / SQLite | Foreign key dan transaksi aktif |
| Preferensi | DataStore | Hanya preferensi non-transaksional |
| Background | WorkManager | Pekerjaan terjadwal yang diperlukan |
| QR | CameraX + ML Kit Barcode Scanning | Scan offline, validasi di domain |
| Security | Android Keystore | Lindungi private signing key |
| Async | Coroutines + Flow | Tidak ada I/O di main thread |
| Waktu | java.time | Timestamp kontrak UTC epoch millis |
| Build | Gradle Kotlin DSL | Dependency terpusat |

Versi dependency dipilih saat implementasi berdasarkan kompatibilitas SDK dan perangkat uji. Jangan menambahkan library tanpa kebutuhan MVP. Tetapkan minSdk setelah baseline perangkat target diperiksa; jangan menaikkannya tanpa alasan.

## 3. Pola Arsitektur

Alur: Compose Screen → ViewModel → UseCase/Domain Service → Repository → Room / Keystore / QR Adapter.

- UI tidak mengakses Room, Keystore, atau signing API langsung.
- ViewModel mengelola state layar, bukan aturan bisnis inti.
- Repository mengabstraksi penyimpanan.
- Domain tidak bergantung pada UI Android.
- Mutasi lintas tabel yang membentuk satu keputusan memakai transaksi Room.
- Penerbitan lisensi, issuance ledger, idempotency record, dan audit harus konsisten secara atomik.
- Hindari generic framework berlebihan.

## 4. Struktur Folder Target

Struktur logis (buat hanya folder yang diperlukan):

    app/src/main/java/com/sumberbarokah/adminapp/
      app/ (MainActivity, navigation, DI)
      core/ (common, database, security, qr, backup, time, ui)
      data/ (local/dao, entity, mapper; repository)
      domain/ (model, repository, usecase, service)
      feature/
        dashboard/
        products/
        tenants/
        devices/
        plans/
        subscriptions/
        payments/
        qrissuer/
        licenses/
        audit/
        backup/

Identitas Android Admin App telah ditetapkan: applicationId `com.sumberbarokah.adminapp` dan namespace `com.sumberbarokah.adminapp`. Gunakan package path `com/sumberbarokah/adminapp/`; jangan memakai tanda hubung atau menyalin namespace POS/Laundry.

## 5. Modul Domain

1. Product Registry.
2. Tenant Registry.
3. Device Registry.
4. Plans & Subscriptions.
5. Manual Payments.
6. QR Issuer.
7. License Management.
8. Credit Management untuk produk/model pelanggan yang memakai kredit.
9. Audit Ledger.
10. Backup & Recovery.

Credit Management terpisah dari Subscription dan License. Pelanggan umum Laundry tidak mengonsumsi kredit per order. Poin loyalitas Laundry juga entitas terpisah.

## 6. Adapter Produk dan Shared Core

Adapter bertanggung jawab mengenali product_id/versi kontrak, memvalidasi struktur QR Request produk, memetakan payload ke model domain, serta membentuk response sesuai kontrak produk.

Shared License Core bertanggung jawab memvalidasi tenant/device/status/paket/pembayaran, menentukan otorisasi, mengelola idempotency dan sequence, meminta signing service, serta menyimpan issuance dan audit.

Identitas tenant lintas aplikasi:
- Aplikasi produk adalah penerbit tenant_id lokal yang stabil (UUID); Admin App tidak membuat atau mengganti tenant_id.
- Admin App membuat primary key internal tenants.id sebagai centralBusinessId dan menyimpan tenant_id produk pada kolom tenant_id.
- Adapter wajib mengembalikan tenant_id produk yang sama dalam QR Response; centralBusinessId hanya untuk pemetaan registry pusat.
- Pembuatan/resolve tenant hanya boleh terjadi dari QR Request produk yang tervalidasi; tenant_id tidak boleh menjadi input bebas yang dapat diketik di UI.

Status adapter:
- POS_PARFUM: adapter pertama; wajib mengikuti kontrak POS yang diverifikasi.
- LAUNDRY_MANAGEMENT: tercatat di Product Registry tetapi DISABLED_PENDING_CONTRACT. Tidak boleh menerbitkan QR sampai kontrak dan implementasi Laundry diverifikasi.
- Produk lain: nonaktif secara default.

Jangan menganggap QR POS kompatibel dengan Laundry.

## 7. State Management

- Setiap layar memiliki ViewModel dan UI state immutable.
- State dibaca melalui Flow dari repository.
- UI mengirim intent/event; ViewModel memanggil use case.
- Bedakan loading, success, empty, validation error, dan operational error.
- Jangan menyimpan data bisnis duplikat di DataStore.
- PIN, password backup, private key, dan secret tidak boleh disimpan di DataStore/SharedPreferences/log.
- Navigasi membawa ID, bukan objek sensitif penuh.

## 8. Database dan Transaksi

Room adalah sumber data utama. Skema rinci ada di docs/03-DATABASE-SCHEMA.md.

- UUID sebagai primary key internal.
- ID bisnis seperti product_id memiliki unique constraint.
- Foreign key aktif.
- Timestamp kontrak disimpan UTC epoch millis.
- Uang disimpan integer Rupiah, bukan Float/Double.
- Kredit disimpan integer.
- Mutasi subscription, payment, issuance, credit ledger, device binding, dan audit memakai transaksi.
- Migration Room eksplisit; destructive migration dilarang pada database produksi.
- Database version dan backup schema version wajib dicatat.

## 9. Keamanan Kunci dan Signature

Hierarki:
- Root Signing Key: offline, tidak disimpan di database/perangkat operasional.
- Administrator Signing Key recoverable: keypair ECDSA P-256 dibuat sebagai key software yang dapat diekspor secara terbatas; private key PKCS#8 disimpan terenkripsi AES-256-GCM dan kunci pembungkus lokalnya dilindungi Android Keystore. Kunci legacy tetap non-exportable di Android Keystore.
- Product Verification Public Key: dipakai aplikasi produk untuk verifikasi.

Private key tidak pernah disimpan plaintext di Room, DataStore, SharedPreferences, log, backup database (`SBADM-BKP`), atau QR. Database hanya menyimpan `key_id`, metadata publik, status, fingerprint, dan sertifikat/otorisasi publik. Untuk kunci recoverable, keypair ECDSA P-256 dibuat melalui JCA sebagai key software; private key PKCS#8 dienkripsi lokal dengan AES-256-GCM menggunakan kunci pembungkus yang dilindungi Android Keystore (`RecoverableSigningKeyStore`). Android Keystore melindungi kunci pembungkus, bukan menyimpan private key recoverable secara langsung. Identitas `key_id` diturunkan deterministik: `adm-` + 12 karakter pertama fingerprint SHA-256 lowercase dari byte X.509 SPKI.

Private key recoverable hanya boleh keluar dari perangkat di dalam payload cadangan kunci terenkripsi dan terautentikasi (`SBADM-KEY`, Argon2id + AES-256-GCM) yang diekspor pemilik melalui SAF. Kunci legacy non-exportable (`admin_signing_*`) tetap dipertahankan tanpa penghapusan atau migrasi diam-diam dan tidak dapat diekspor melalui `SBADM-KEY`.

Pemulihan identitas Admin yang sama dilakukan dari file `SBADM-KEY` melalui validasi header/versi, dekripsi GCM/AAD, validasi PKCS#8 & SPKI, challenge sign/verify, pencocokan ulang fingerprint & `key_id`, reauth PIN, dan konfirmasi eksplisit sebelum mengganti key aktif. Pembuatan/rotasi key baru menghasilkan identitas baru; jika tidak ada cadangan kunci lama, recovery membuat key administrator baru dan tetap mengikuti alur Root authorization. Autentikasi ulang diperlukan sebelum verifikasi pembayaran, penerbitan lisensi, revoke, export backup, dan recovery.

Untuk POS v2, signing menggunakan ECDSA P-256 / `SHA256withECDSA` (DER Base64URL tanpa padding) dan verifikasi SPKI tetap gagal tertutup bila key tidak tersedia atau tidak cocok. Format sertifikat Root-to-Administrator dan detail kontrak produk selain POS tetap pending.

## 10. QR Processing dan Idempotency

1. Scan dan decode QR sebagai input tidak tepercaya.
2. Validasi ukuran, encoding, versi, product_id, dan adapter.
3. Validasi challenge, request_id, waktu berlaku, tenant, dan device.
4. Muat status bisnis dari database.
5. Tampilkan ringkasan dan tindakan yang diizinkan.
6. Setelah konfirmasi administrator, jalankan transaksi penerbitan.
7. Bentuk payload sesuai kontrak adapter dan sign.
8. Simpan issuance, idempotency record, sequence, dan audit secara atomik.
9. Tampilkan QR Response hanya jika seluruh proses berhasil.

Request expired/replay, salah produk/tenant/device ditolak. Request yang sama tidak boleh menggandakan masa aktif atau sequence. Signature gagal berarti tidak ada response sukses. Terapkan batas ukuran payload dan parsing defensif.

## 11. Pembayaran dan Hak Produk

- Pembayaran manual diverifikasi administrator; tanpa payment gateway MVP.
- Payment record terpisah dari subscription dan license issuance.
- Paket dan entitlement dikonfigurasi per produk.
- Demo/grace/expiry adalah kebijakan per produk; jangan hardcode nilai POS untuk Laundry.
- Laundry pelanggan umum memakai subscription SaaS dan tidak mengonsumsi kredit.
- Laundry mitra parfum memakai credit lot: berlaku 12 bulan sejak lot diterima dan dikonsumsi FEFO.
- Poin loyalitas Laundry bukan kredit order.
- Admin App mencatat grant dan transaksi kredit yang diterima/diotorisasi. Konsumsi order offline hanya sah jika ada bukti/rekonsiliasi bertanda tangan dari aplikasi Laundry. Jangan mengurangi saldo pusat hanya dari QR Request yang tidak tepercaya.
- Credit adapter Laundry nonaktif sampai kontrak integrasi diverifikasi.

## 12. Backup dan Recovery

MVP mendukung backup manual terenkripsi ke file yang dapat dipindahkan. Validasi format, versi schema, ukuran, integritas, dan kelengkapan sebelum restore. Restore berjalan dalam maintenance mode. Jangan menimpa database aktif sebelum backup lolos validasi.

Backup database (`SBADM-BKP`) tidak menyertakan private signing key. Untuk memindahkan/memulihkan identitas Administrator Signing Key yang sama antarinstalasi atau perangkat, gunakan fitur cadangan kunci terenkripsi terpisah (`SBADM-KEY`, Argon2id + AES-256-GCM) melalui SAF. Jika pemilik tidak memiliki cadangan kunci recoverable yang valid, perangkat baru membuat Administrator Signing Key recoverable baru. Identitas baru memerlukan pembaruan pin public key pada aplikasi POS dan Root authorization untuk aktivasi otoritas baru; Root authorization tetap fail-closed sampai protokol resmi tersedia.

Format kedua jenis backup harus versioned dan menggunakan authenticated encryption (AES-256-GCM) dengan kunci turunan password backup (Argon2id), salt, nonce acak, serta parameter KDF yang tersimpan di envelope. Password tidak disimpan. Backup tidak boleh bergantung pada Keystore perangkat lama.


## 12A. Keputusan Final Backup Envelope dan Recovery (T14)

Keputusan ini mengikat implementasi T14 dan menggantikan bagian backup yang sebelumnya masih berupa contoh/pending.

### Enkripsi dan KDF
- Cipher: AES-256-GCM.
- KDF: Argon2id dengan parameter tetap MVP: memory 19 MiB, iterations 2, parallelism 1, output 32 byte.
- Salt: 16 byte acak kriptografis per backup.
- Nonce: 12 byte acak kriptografis per enkripsi; jangan pernah menggunakan ulang nonce dengan key yang sama.
- Authentication tag: 16 byte.
- Implementasi Argon2id wajib memakai library Android/JVM yang terpelihara dan kompatibel dengan konfigurasi Gradle/minSdk proyek. Versi dependency ditentukan setelah pemeriksaan repository, bukan ditebak.
- Parameter selain nilai di atas ditolak. Jangan menurunkan parameter otomatis untuk perangkat lambat. Jika performa/perangkat tidak memadai, hentikan dan laporkan blocker untuk keputusan pemilik.

### Envelope berversi
Envelope binary harus memiliki magic tetap `SBADM-BKP`, format version, header length terbatas, cipher/KDF identifiers, parameter KDF, salt, nonce, backup_id, created_at, schema_version, app_version, ciphertext length, ciphertext, dan tag. Encoding integer/byte order ditetapkan konsisten dalam implementasi dan diuji dengan golden fixtures.
- Seluruh header bytes persis yang dibaca harus menjadi AES-GCM AAD.
- Parser menolak magic/version/algorithm tidak dikenal, field duplikat, panjang tidak konsisten, trailing bytes, overflow, dan parameter di luar nilai yang disetujui.
- Batas MVP: header maksimum 4 KiB dan file backup maksimum 512 MiB. Batas diterapkan sebelum alokasi/dekripsi.
- Ciphertext mencakup snapshot database yang diperlukan; private key Android Keystore tidak pernah disertakan.
- `backup_records.integrity_digest` menyimpan SHA-256 dari keseluruhan file terenkripsi yang berhasil diekspor; autentikasi payload tetap bergantung pada GCM tag, bukan digest saja.

### Snapshot dan restore atomik
- Sebelum snapshot, hentikan penerimaan mutasi baru, tunggu transaksi aktif selesai, lakukan checkpoint WAL yang sesuai, lalu ambil snapshot SQLite konsisten. Jangan menyalin file database utama saat WAL masih berisi transaksi yang belum tergabung.
- Seluruh proses file/crypto berada di dispatcher I/O; file sementara dibatasi dan dibersihkan pada semua jalur gagal/cancel.
- Restore: parse/batasi envelope → derive key → verifikasi GCM/AAD → dekripsi ke file sementara → validasi schema/app compatibility → SQLite `integrity_check` dan `foreign_key_check` → baru minta reauth dan masuk maintenance mode untuk penggantian.
- Tutup semua handle Room/SQLite, simpan salinan rollback database aktif, lakukan penggantian atomik sejauh didukung filesystem, buka kembali database dan verifikasi. Jika tahap penggantian/reopen gagal, pulihkan salinan rollback sebelum keluar maintenance mode.
- File tidak valid tidak pernah menyentuh database aktif. Jangan menghapus rollback copy sampai database hasil restore berhasil dibuka dan diverifikasi.

### Recovery dan batas offline
- Restore database (`SBADM-BKP`) pada perangkat yang sama tidak memulihkan private key; gunakan restore kunci terenkripsi (`SBADM-KEY`) untuk memulihkan identitas signing key recoverable yang sama (kunci legacy non-exportable hanya tetap tersedia jika Keystore perangkat yang sama masih utuh).
- Jika tidak ada cadangan kunci lama, perangkat pengganti membuat Administrator Signing Key baru. Aktivasi key baru pada jalur recovery lintas otoritas mensyaratkan Root authorization yang diverifikasi terhadap Root public key tepercaya yang sudah diprovision.
- Root authorization harus mengikat identitas perangkat baru, fingerprint public key, authorization ID unik, masa berlaku, dan proteksi replay. Format byte/certificate Root yang belum disepakati tetap pending; jangan mengarang implementasinya.
- Sebelum perangkat baru diaktifkan, pemilik wajib menyatakan perangkat lama tidak digunakan lagi dan menonaktifkannya secara operasional (misalnya mengamankan/menghapus instalasi atau menyimpan perangkat agar tidak dapat dipakai).
- Karena sistem offline, Admin App tidak dapat menjamin pencabutan teknis pada perangkat lama yang sedang terputus. Perangkat lama yang masih menyimpan key dan database dapat tetap memiliki kemampuan lokal sampai dinonaktifkan secara fisik/operasional atau menerima mekanisme pencabutan tepercaya. UI wajib menjelaskan batasan ini; jangan mengklaim jaminan single-active-admin secara teknis.
- Jika Root public key/protokol authorization belum tersedia atau verifikasi gagal, recovery lintas perangkat harus fail-closed. Tidak ada bypass lokal.


## 13. Konfigurasi dan Environment

Aplikasi Android tidak memerlukan .env runtime untuk secret. Jangan menanam secret signing/root key di BuildConfig, resource, source code, atau repository.

Konfigurasi build non-secret: applicationId dan namespace Admin App wajib `com.sumberbarokah.adminapp`, SDK, versionCode, versionName, dan feature flags debug/test. Debug signing palsu tidak boleh aktif pada release. Jika CI membutuhkan variabel, dokumentasikan hanya nama non-secret; secret disimpan di GitHub Actions Secrets. Jangan membuat .env tanpa kebutuhan nyata.

## 14. Error Handling

Kode domain minimum:
- VALIDATION_ERROR
- NOT_FOUND
- CONFLICT
- PRODUCT_DISABLED
- ADAPTER_UNAVAILABLE
- REQUEST_EXPIRED
- REPLAY_DETECTED
- BINDING_MISMATCH
- SUBSCRIPTION_INACTIVE
- PAYMENT_NOT_VERIFIED
- DEVICE_NOT_AUTHORIZED
- SIGNING_UNAVAILABLE
- BACKUP_INVALID
- BACKUP_INCOMPATIBLE
- RECOVERY_NOT_AUTHORIZED
- STORAGE_FAILURE

Pesan UI harus dapat ditindaklanjuti, tanpa stack trace/secret. Log tidak boleh mencatat PIN, password backup, private key, payload sensitif utuh, atau bukti pembayaran lengkap.

## 15. Kinerja dan Offline

Semua fungsi inti berjalan tanpa internet. Jangan menampilkan status sinkronisasi server yang tidak ada. Database dan kamera tidak berjalan di main thread. Tangani kamera tidak tersedia/izin ditolak. Jika ruang habis atau database gagal ditulis, hentikan mutasi dan jangan memberi status sukses palsu.

## 16. Pending

- Package/applicationId/namespace Admin App.
- SDK minimum setelah baseline perangkat.
- Algoritma signature dan canonical serialization kompatibel POS.
- QR schema final POS dan Laundry.
- Root authorization certificate dan key rotation.
- Library Argon2id Android/JVM yang kompatibel dengan Gradle/minSdk (harus diverifikasi sebelum implementasi).
- Root authorization certificate/protocol dan provisioning Root public key tepercaya.
- Batas perangkat per paket dan kebijakan perpindahan.
- Demo/grace/expiry Laundry.
- Pembuktian konsumsi kredit offline Laundry.
- Distribusi public key ke aplikasi produk.

## 17. Kriteria Selesai Fase 2

Stack dan pola arsitektur ditetapkan; batas Shared License Core/adapter jelas; offline-first dan single-admin dipertahankan; keamanan key, QR, idempotency, backup, recovery memiliki batas eksplisit; hal yang belum diketahui tetap pending; skema dan migrasi dirinci di docs/03-DATABASE-SCHEMA.md.
