# 06 — AI CODING RULES
# PLATFORM ADMINISTRATOR APP

**Status:** Baseline aturan implementasi — Fase 4  
**Acuan wajib:** 01–05  
**Penulis kode:** Google AI Studio  
**Pemilik keputusan dan auditor:** Project owner + ChatGPT

## 1. Prinsip Implementasi

1. Implementasikan hanya task aktif pada `docs/07-TASK-ROADMAP.md`.
2. Dokumen `docs/01-PRD.md` sampai `docs/08-TEST-CHECKLIST.md` adalah Single Source of Truth.
3. Jangan menambah fitur, tabel, kolom, dependency, service, atau abstraksi yang tidak diperlukan task.
4. Jangan mengubah perilaku yang sudah berjalan di luar ruang lingkup task.
5. Jangan mengarang kontrak QR, algoritma signature, canonical serialization, Root certificate, format backup, atau kebijakan Laundry yang berstatus pending.
6. Jika ada konflik antar dokumen, hentikan perubahan pada bagian terkait dan laporkan nama dokumen, bagian, serta konflik. Jangan memilih asumsi sendiri.
7. MVP offline-first; jangan menambah backend, REST, Firebase, login cloud, atau sinkronisasi server.

## 2. Referensi dan Identitas Proyek

- Platform: Android.
- Bahasa: Kotlin.
- UI: Jetpack Compose + Material 3.
- Arsitektur: MVVM, Repository, UseCase/Domain Service.
- DI: Hilt.
- Database: Room/SQLite.
- Preferensi nontransaksional: DataStore.
- Async: Coroutines + Flow.
- QR: CameraX + ML Kit.
- Security: Android Keystore.
- Background: WorkManager hanya bila task membutuhkan.
- Struktur paket mengikuti `docs/02-ARCHITECTURE.md`.
- applicationId dan namespace Admin App wajib `com.sumberbarokah.adminapp` untuk keduanya. Jangan mengganti, menambahkan suffix, atau menyalin identitas POS/Laundry.

## 3. Aturan Database

1. Skema harus persis mengikuti `docs/03-DATABASE-SCHEMA.md`.
2. Nama tabel dan kolom tidak boleh diganti atau diterjemahkan.
3. Primary key internal UUID string, kecuali `admin_security_state.id` yang integer tunggal.
4. Timestamp INTEGER UTC epoch milliseconds.
5. Uang INTEGER Rupiah; kredit INTEGER; jangan gunakan Float/Double.
6. Foreign key, unique constraint, dan index wajib sesuai schema.
7. Jangan hard-delete histori pembayaran, subscription, license issuance, credit ledger, device binding, atau audit.
8. Setiap perubahan schema wajib menaikkan Room database version dan menyediakan migration eksplisit.
9. Dilarang destructive migration pada build produksi.
10. Semua aturan lintas tabel divalidasi pada domain transaction, bukan hanya UI.
11. Mutasi domain + ledger/histori + audit yang terkait harus atomik.
12. Jangan membuat tabel/kolom baru untuk mempermudah implementasi tanpa memperbarui dokumen dan melewati persetujuan.

## 4. Aturan Domain yang Tidak Boleh Dilanggar

- `product_id` permanen; product/tenant/device selalu terikat dan terisolasi.
- Laundry `STANDARD_SUBSCRIPTION` memakai subscription SaaS dan tidak mengonsumsi kredit.
- Laundry `PERFUME_PARTNER_CREDIT` memakai `credit_lots` dan `credit_ledger`, bukan subscription sebagai pengganti kredit.
- Kredit mitra berlaku 12 bulan kalender sejak `received_at`, dikonsumsi FEFO.
- Poin loyalitas tidak digabungkan dengan kredit.
- Laundry adapter tetap `DISABLED_PENDING_CONTRACT`; jangan menerbitkan QR atau merekonsiliasi kredit Laundry sebelum kontrak dan bukti integrasi diverifikasi.
- POS adapter hanya boleh diaktifkan untuk signing produksi setelah kontrak aktual POS dan format kriptografi diverifikasi. Kontrak konseptual bukan format byte final.
- Pembayaran manual belum sah sebelum diverifikasi.
- Demo bukan pembayaran.
- QR Request bukan bukti pembayaran atau bukti konsumsi kredit.
- Retry tidak boleh menggandakan subscription, license sequence, payment allocation, credit ledger, atau audit action.
- Signing gagal berarti tidak ada QR sukses (fail-closed).

## 5. Aturan Keamanan

1. Jangan pernah menanam Root private key, Administrator private key, PIN, password backup, token, atau secret di source, resource, BuildConfig, log, test fixture rilis, maupun repository.
2. Private signing key hanya diakses melalui `SigningService` dan `RecoverableSigningKeyStore` (atau alias legacy Android Keystore). Jangan pernah mengekspor private key plaintext; satu-satunya ekspor yang diizinkan adalah payload cadangan kunci terenkripsi `SBADM-KEY` (Argon2id + AES-256-GCM).
3. Root Signing Key tetap offline dan tidak digunakan untuk signing lisensi harian.
4. Product App hanya menerima public key/chain untuk verifikasi.
5. Autentikasi ulang untuk pembayaran verify/reject, penerbitan lisensi, revoke/suspend sensitif, backup export/restore, cadangan/pemulihan kunci, dan recovery.
6. Input QR dan file backup adalah input tidak tepercaya: batasi ukuran, validasi encoding/versi, tangani malformed input.
7. Jangan tampilkan stack trace, secret, private key, payload sensitif utuh, atau URI privat ke log/UI.
8. Jangan membuat fallback unsigned QR, debug key, atau bypass recovery pada release.
9. Backup wajib authenticated encryption; validasi lengkap sebelum database atau key aktif disentuh.
10. Root authorization tidak boleh dilewati pada recovery otoritas baru. Restore database (`SBADM-BKP`) tidak memulihkan private key lama; gunakan restore kunci terenkripsi (`SBADM-KEY`) untuk identitas key recoverable yang sama.
11. Gunakan prinsip least privilege dan fail-closed.


## 5A. Aturan Wajib T14 — Backup, Restore, dan Recovery

1. Gunakan hanya AES-256-GCM dengan Argon2id parameter tetap: 19 MiB, 2 iterations, parallelism 1, output 32 byte; salt 16 byte, nonce 12 byte, tag 16 byte.
2. Jangan membuat algoritma kriptografi, KDF, envelope, parser, atau primitive sendiri. Gunakan library Argon2id Android/JVM yang terpelihara; periksa Gradle/minSdk dan kompatibilitas sebelum memilih versi. Jangan mengarang versi dependency.
3. Jangan mengubah/menurunkan parameter KDF, cipher, ukuran salt/nonce/tag, atau batas envelope tanpa persetujuan pemilik.
4. Envelope database wajib memakai magic `SBADM-BKP` (header maks. 4 KiB, file maks. 512 MiB). Envelope cadangan signing key terpisah wajib memakai magic `SBADM-KEY` (header maks. 4 KiB, file maks. 64 KiB). Seluruh header wajib diautentikasi sebagai AES-GCM AAD. Tolak algoritma/parameter/versi/ukuran tidak dikenal sebelum alokasi besar.
5. Password, derived key, plaintext snapshot, private key plaintext, dan secret tidak boleh disimpan permanen, dikirim ke log, atau dimasukkan ke backup database `SBADM-BKP`. Private key hanya boleh keluar dari perangkat di dalam payload terenkripsi `SBADM-KEY`. Bersihkan buffer/file sementara secepat mungkin.
6. Jangan menyalin database utama ketika WAL masih memiliki transaksi committed yang belum di-checkpoint. Gunakan snapshot SQLite konsisten dan barrier transaksi.
7. Restore tidak boleh mengganti database aktif sebelum autentikasi GCM, kompatibilitas, SQLite integrity_check, dan foreign_key_check berhasil.
8. Restore wajib maintenance mode, rollback copy, verifikasi reopen, dan pemulihan rollback saat gagal.
9. Restore database `SBADM-BKP` tidak memulihkan private key lama. Kunci legacy non-exportable tidak dapat diekspor dan tidak boleh dihapus/dimigrasi diam-diam; pemulihan identitas key recoverable wajib melalui file `SBADM-KEY` dengan validasi lengkap.
10. Recovery perangkat baru tanpa cadangan kunci lama wajib membuat key baru dan memverifikasi Root authorization terhadap Root public key tepercaya. Jika key/protokol Root belum tersedia, laporkan blocker dan fail-closed; jangan membuat fake key/certificate atau bypass.
11. Pemilik wajib menonaktifkan perangkat lama secara operasional sebelum perangkat baru diaktifkan. Jangan mengklaim aplikasi offline dapat mencabut perangkat lama yang terputus atau menjamin single-active-admin secara teknis.
12. Jangan mengaktifkan recovery lintas perangkat hanya berdasarkan password backup atau PIN lokal.


## 6. Aturan UI dan State

- UI hanya Compose; UI tidak mengakses DAO, Room, Keystore, atau SigningService secara langsung.
- ViewModel mengekspos immutable UI state dan menerima event/action.
- State list minimal membedakan loading, content, empty, dan error.
- Aksi mutasi menampilkan sukses hanya setelah transaksi commit.
- Tombol aksi dinonaktifkan saat proses berlangsung untuk mencegah double submit.
- Error ditampilkan dekat field atau konteks tindakan dan menggunakan error contract di `05-API-CONTRACT.md`.
- Ikuti token warna, tipografi, spacing, touch target, navigasi, serta layout ponsel/tablet pada `04-UI-UX-DESIGN.md`.
- Jangan menambah layar/flow di luar MVP.
- Tidak ada status sinkronisasi server karena MVP tidak memakai backend.

## 7. Kualitas dan Error Handling

- Tidak ada I/O database, file, kamera, atau crypto pada main thread.
- Gunakan coroutine dispatcher yang tepat dan lifecycle-aware collection.
- Tangani izin kamera ditolak, kamera tidak tersedia, file tidak dapat dibuka, storage penuh, database error, dan proses dibatalkan.
- Validasi input di domain; validasi UI hanya membantu pengguna.
- Gunakan sealed result/domain error yang dipetakan ke kode pada API Contract.
- Jangan menelan exception atau mengembalikan sukses default.
- Jangan retry otomatis untuk mutasi non-idempotent.
- Gunakan transaksi Room untuk konsistensi lintas tabel.
- Jangan mengklaim fitur berhasil hanya karena tombol ditekan.

## 8. Struktur dan Dependency

- Ikuti struktur target di `02-ARCHITECTURE.md`; buat folder seperlunya.
- Hindari file raksasa, duplikasi aturan domain, singleton manual, service locator, dan generic framework berlebihan.
- Jangan menambah library jika Android/Kotlin/Jetpack yang ada sudah cukup.
- Dependency baru harus disertai alasan dan kompatibilitas minSdk/target SDK.
- Jangan mengubah Gradle/plugin/SDK secara luas untuk menyelesaikan task lokal.
- Jangan mengubah applicationId/namespace tanpa keputusan eksplisit.

## 9. Git dan Checkpoint

Untuk setiap task:
1. Baca task dan prasyarat roadmap.
2. Periksa kondisi repository dan file target sebelum edit.
3. Ubah hanya target file dan file pendukung yang benar-benar diperlukan.
4. Jalankan build serta test yang relevan.
5. Laporkan daftar file berubah, ringkasan, hasil command/test, dan blocker.
6. Jangan mengklaim CI/GitHub lulus tanpa bukti run/commit yang dapat diperiksa.
7. Berhenti setelah task selesai; jangan lanjut task berikutnya tanpa instruksi.
8. Pemilik proyek melakukan checkpoint commit/push setelah status [LULUS].

Jangan menghapus atau menimpa perubahan lokal yang bukan bagian task. Jangan melakukan force push.

## 10. Format Laporan AI Studio

Wajib laporkan:
- Task ID dan status.
- File dibuat/diubah.
- Perubahan fungsional.
- Build/test yang benar-benar dijalankan dan hasilnya.
- Risiko atau keterbatasan yang belum selesai.
- Konfirmasi tidak mengubah file di luar scope, atau daftar pengecualian beserta alasan.

Status:
- **SELESAI**: implementasi dan kriteria task terpenuhi, hasil test dilaporkan.
- **TERHALANG**: prasyarat/kontrak belum tersedia; jangan membuat asumsi.
- **GAGAL**: build/test gagal atau acceptance criteria tidak terpenuhi.

## 11. Larangan Mutlak

- Jangan membuat kode untuk seluruh aplikasi sekaligus.
- Jangan mengubah dokumen requirement diam-diam.
- Jangan menambah fitur Backlog V2 ke MVP.
- Jangan mengaktifkan adapter Laundry.
- Jangan mengunci format QR/signature/backup yang masih pending.
- Jangan menggunakan mock/fake key atau data palsu pada release.
- Jangan menghapus histori atau menggunakan destructive migration.
- Jangan melakukan audit berulang untuk masalah minor; fokus pada Blocker/Critical sesuai protokol proyek.
