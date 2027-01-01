# 01 — PRODUCT REQUIREMENTS DOCUMENT (PRD)
# PLATFORM ADMINISTRATOR APP

**Status:** Baseline kebutuhan produk — Fase 1
**Fase:** 1 — Requirement & Product Definition
**Platform:** Android
**Model operasional:** Offline-first, single administrator device pada MVP
**Repository:** nizamkhadijah-ind/Platform-Administrator-app

---

## 1. Tujuan Dokumen dan Sumber Keputusan

Dokumen ini adalah Single Source of Truth kebutuhan Platform Administrator App.

Klasifikasi informasi:
- **[POS-BASELINE]**: ketentuan yang telah ditemukan pada dokumen POS Parfum.
- **[LAUNDRY-BASELINE]**: ketentuan yang telah ditemukan pada dokumen Laundry.
- **[ADMIN-DECISION]**: keputusan produk Admin App yang disepakati dalam proyek ini.
- **[PENDING]**: detail yang belum boleh dianggap final dan harus diputuskan pada fase teknis atau setelah kontrak produk tersedia.

Dokumen POS Parfum menjadi acuan standar struktur dokumentasi dan integrasi QR/license karena dokumennya telah memiliki PRD, Architecture, Database Schema, dan API Contract yang saling terkait. Ketentuan domain POS tidak otomatis diterapkan ke Laundry.

Dokumen Laundry masih memiliki beberapa spesifikasi yang tersebar dan belum lengkap untuk integrasi Admin App. Kekosongan tersebut akan dilengkapi melalui keputusan proyek Platform Administrator App dan dicatat sebagai [ADMIN-DECISION], tanpa mengubah repositori Laundry.

## 2. Ringkasan Produk

Platform Administrator App adalah aplikasi Android privat untuk pemilik platform yang mengelola registrasi produk, tenant, perangkat, paket, langganan, pembayaran, penerbitan QR Response, lisensi, audit, serta backup dan recovery.

Aplikasi ini merupakan pusat administrasi bagi beberapa aplikasi pelanggan yang berdiri sendiri.

Batas sistem:
- Admin App adalah APK dan repository terpisah dari seluruh aplikasi pelanggan.
- Admin App tidak menggabungkan kode atau database operasional POS/Laundry.
- Admin App tidak menjalankan transaksi kasir atau operasional laundry.
- Komunikasi awal dengan aplikasi pelanggan menggunakan pertukaran QR dua arah secara offline.
- Server pusat tidak wajib untuk MVP.

## 3. Target Pengguna dan Aktor

### 3.1 Administrator Platform
Satu pemilik platform yang:
- Mengelola produk dan tenant.
- Mengelola perangkat.
- Menentukan paket dan entitlement.
- Memverifikasi pembayaran manual.
- Menerbitkan QR Response dan lisensi.
- Mengelola status lisensi.
- Melakukan backup dan recovery.

### 3.2 Aplikasi Produk
Aplikasi pelanggan yang mengirim QR Request dan menerima QR Response.

Aplikasi produk hanya memiliki public key untuk memverifikasi signature. Private signing key tidak boleh ditanam atau disimpan di aplikasi pelanggan.

### 3.3 Batas Pengguna MVP
- Satu administrator utama.
- Satu perangkat administrator utama.
- Multi-admin aktif dan delegasi kewenangan bukan MVP.

## 4. Produk dalam Platform

Product Registry harus dapat menampung beberapa produk tanpa mengubah inti lisensi.

Produk awal:

| product_id | Produk | Status integrasi |
|---|---|---|
| POS_PARFUM | POS Parfum Refill | QR Request sudah tersedia; kontrak QR terdokumentasi |
| LAUNDRY_MANAGEMENT | Laundry Management / Zamira Wash | Fondasi lisensi lokal ada; QR Request belum terbukti tersedia |

Identitas Android yang diketahui:

| Produk | applicationId | namespace |
|---|---|---|
| POS Parfum | com.sumberbarokah.parfummatrix | com.sumberbarokah.posparfumrefill |
| Platform Administrator App | com.sumberbarokah.adminapp | com.sumberbarokah.adminapp |
| Laundry | com.sumberbarokah.zamira | com.nizamkhadijah.laundrymanagement |

Aturan:
- product_id adalah identitas produk platform yang permanen dan unik.
- applicationId adalah identitas paket Android; bukan pengganti product_id.
- Perubahan applicationId/namespace tidak otomatis mengubah product_id, tenant_id, device binding, atau kontrak lisensi.
- Setiap produk memiliki adapter, versi protokol, skema paket, dan entitlement yang terdaftar.
- Produk baru tidak boleh menerbitkan lisensi sebelum identitas dan kontrak integrasinya disetujui.

## 5. Baseline Integrasi POS Parfum

**[POS-BASELINE]** Sumber utama:
- POS: docs/01-PRD.md
- POS: docs/02-ARCHITECTURE.md
- POS: docs/03-DATABASE-SCHEMA.md
- POS: docs/05-API-CONTRACT.md

Kontrak QR POS yang sudah terdokumentasi:
- Aplikasi POS membuat tenant UUID lokal yang stabil saat registrasi usaha; nilai tersebut dikirim sebagai tenant_id pada QR Request.
- Admin App mempertahankan tenant_id dari POS dan membuat centralBusinessId internal terpisah untuk registry pusat; QR Response mengikat tenant_id POS yang sama.
- QR Request memuat challenge acak, request_id, product_id, tenant_id, device_id, jenis permintaan, versi aplikasi/kontrak, dan metadata lisensi yang diperlukan.
- Challenge berlaku maksimal 10 menit.
- Request kedaluwarsa atau challenge yang sudah digunakan ditolak.
- QR Response secara konseptual memuat challenge yang sama, product_id, tenant_id, device_id tujuan, license_id, license_sequence, plan, entitlement, key_id, dan signature.
- POS memverifikasi signature, kecocokan challenge/request aktif, binding produk/tenant/perangkat, expiry, replay, dan sequence rollback.
- QR Response harus idempotent; pemindaian ulang tidak boleh menggandakan masa aktif.

Batas kepastian:
- Format byte final, canonical serialization, algoritma signature, dan detail final key rotation belum dinyatakan final oleh kontrak POS.
- Admin App tidak boleh mengarang atau mengunci format final sebelum fase arsitektur dan desain keamanan.
- QR Request bukan otorisasi dan bukan bukti pembayaran.

## 6. Baseline Integrasi Laundry

**[LAUNDRY-BASELINE]** Dokumen Laundry yang telah diperiksa mencakup PROJECT_BASELINE.md, PRODUCT_SPECIFICATION.md, IMPLEMENTATION_ROADMAP.md, MVP_SCOPE_AND_ACCEPTANCE.md, DATABASE_PHYSICAL_SPECIFICATION.md, dan konfigurasi Gradle.

Fakta yang diketahui:
- Produk bernama ZAMIRA WASH.
- applicationId: com.sumberbarokah.zamira.
- namespace: com.nizamkhadijah.laundrymanagement.
- Aplikasi operasional bersifat offline-first.
- Laundry memiliki konsep lisensi/cache lokal terbatas dan konfigurasi pinned public key.
- Lisensi aplikasi, kredit transaksi mitra, dan poin loyalitas adalah hak/saldo berbeda; ketiganya wajib memiliki model data, ledger, expiry, dan aturan penggunaan yang terpisah.
- **Perbedaan model bisnis Laundry yang teridentifikasi dari dokumen:** PROJECT_BASELINE membedakan pelanggan umum berlangganan (tidak dibatasi kredit transaksi) dan Laundry mitra program parfum (menggunakan kredit transaksi per order). Kredit mitra diberikan per lot, berlaku 12 bulan, dan dikonsumsi dengan FEFO; ketika kredit habis, order baru dikunci sementara akses data dan backup/migrasi tetap tersedia. Poin loyalitas merupakan saldo terpisah.
- **Keputusan model bisnis Laundry [ADMIN-DECISION]:** Laundry memiliki dua jenis pelanggan yang berbeda. (1) **Pelanggan umum** memakai model langganan aplikasi SaaS seperti POS Parfum: membayar paket/langganan untuk masa aktif dan entitlement fitur; tidak menggunakan kredit per order. (2) **Pelanggan mitra parfum** memakai model kredit transaksi: setiap order baru yang berhasil disimpan mengonsumsi satu kredit; kredit diberikan per lot, berlaku 12 bulan sejak diterima, dan dikonsumsi dengan FEFO. Ketika kredit mitra habis, pembuatan order baru dikunci sementara akses data dan backup/migrasi tetap tersedia sesuai kebijakan produk.
- **Pemisahan hak wajib:** lisensi/masa aktif aplikasi, entitlement fitur, kredit transaksi mitra, dan poin loyalitas adalah hak/saldo berbeda. Jangan memodelkan kredit mitra sebagai masa aktif lisensi atau mengurangi kredit pada pelanggan umum.
- Model langganan pelanggan umum mengikuti pola SaaS POS Parfum, tetapi harga paket, durasi, demo, grace period, status setelah grace, dan entitlement Laundry tetap dapat memiliki konfigurasi sendiri; jangan otomatis menyalin nilai 14 hari demo atau 30 hari grace dari POS.
- Dokumen Laundry docs/01-PRD.md memiliki pernyataan lama bahwa setiap order mengonsumsi kredit. Keputusan Admin App ini mengikuti pemisahan model yang dijelaskan dalam docs/PROJECT_BASELINE.md dan konfirmasi pemilik proyek. Repo Laundry tidak diubah; inkonsistensi sumber dicatat sebagai hal yang perlu direkonsiliasi di repo Laundry pada pekerjaan terpisah.
- Admin pusat dan lisensi penuh merupakan bagian pengembangan lanjutan, bukan bukti bahwa integrasi QR sudah tersedia.

Status:
- QR Request/Response Laundry belum dapat diverifikasi.
- Tidak boleh mengasumsikan QR POS kompatibel dengan Laundry.
- Tidak boleh membuat atau mengubah kode maupun dokumen di repository Laundry dalam proyek Admin App.
- Kekurangan spesifikasi Laundry yang diperlukan untuk integrasi Admin App ditetapkan melalui dokumen Admin App ini dan dokumen teknis berikutnya.
- Integrasi QR Laundry dikerjakan setelah Admin App selesai dibangun; adapter tetap nonaktif selama kontrak QR dan implementasi Laundry belum tersedia serta diverifikasi. Product Registry dan Shared License Core tetap menyiapkan dukungan produk Laundry sejak awal.

## 7. Model Identitas dan Isolasi Data

### 7.1 Product
- product_id permanen dan unik.
- Product Registry menyimpan nama, status, versi kontrak, adapter, dan metadata integrasi.
- Produk yang pernah memiliki histori tidak dihapus permanen; gunakan status nonaktif.

### 7.2 Tenant
- Tenant adalah pelanggan/instansi dalam satu produk.
- tenant_id unik dan stabil dalam lingkup platform.
- Pemilik yang sama dapat memiliki tenant berbeda untuk produk berbeda.
- Tenant dari POS tidak otomatis menjadi tenant Laundry.
- Status tenant dan status langganan adalah dua hal berbeda.

### 7.3 Device
- device_id adalah identitas instalasi yang dibuat secara acak dan stabil.
- Jangan menggunakan IMEI, nomor telepon, atau serial hardware sebagai device identity.
- Device Registry mengikat device_id ke product_id dan tenant_id.
- Perangkat yang dicabut (`REVOKED`) tidak boleh diotorisasi ulang secara otomatis lewat QR Request; pemulihan perangkat `REVOKED` hanya dapat dilakukan melalui alur pemulihan eksplisit di UI Device Registry setelah lolos validasi identitas dan kelayakan lisensi/kuota, dengan mempertahankan riwayat pencabutan sebelumnya.
- Perangkat berstatus `REJECTED` dapat dihapus melalui UI Device Registry dengan konfirmasi eksplisit agar perangkat dengan identitas instalasi (`device_id`) yang sama dapat mengajukan pendaftaran baru tanpa menghapus histori audit atau data domain lain.
- Restore database tidak otomatis mengotorisasi perangkat baru.

## 8. Cakupan MVP

Semua sembilan modul berikut merupakan cakupan MVP.

### 8.1 Product Registry
Fungsi:
- Menambah dan mengubah metadata produk.
- Menetapkan product_id.
- Mengaktifkan/menonaktifkan produk.
- Menetapkan adapter dan versi protokol.
- Menampilkan status kesiapan integrasi.

Aturan:
- product_id tidak boleh duplikat atau berubah diam-diam.
- Produk yang dinonaktifkan tidak menghapus histori.
- Adapter yang belum siap tidak boleh digunakan untuk penerbitan QR.

### 8.2 Tenant Registry
Fungsi:
- Mendaftarkan tenant pada produk tertentu.
- Menyimpan identitas pemilik/usaha.
- Melihat status tenant, paket, dan langganan.
- Menangguhkan atau mengaktifkan tenant sesuai kebijakan.

Aturan:
- Tenant selalu terikat ke satu product_id dan identitas tenant_id berasal dari aplikasi produk.
- Aplikasi produk membuat UUID tenant_id lokal yang stabil; Admin App tidak membuat atau mengganti tenant_id tersebut.
- Admin App membuat centralBusinessId internal untuk record registry pusat. centralBusinessId dan tenant_id adalah dua identitas berbeda dan harus dipetakan secara eksplisit.
- Data tenant antarproduk terisolasi; tenant_id tidak boleh dipindahkan ke product_id lain.
- Tenant dibuat/di-resolve dari QR Request yang telah tervalidasi, bukan dari input tenant_id bebas pada UI.
- Duplikasi product_id + tenant_id harus idempotent; konflik identitas/model pelanggan ditolak.
- Perubahan identitas dan status administratif tercatat pada audit.

### 8.3 Device Registry
Fungsi:
- Melihat daftar perangkat tenant.
- Mengotorisasi perangkat.
- Menangguhkan, menolak pendaftaran awal (`REJECTED`), atau mencabut (`REVOKED`) perangkat.
- Memulihkan perangkat berstatus `REVOKED` yang memenuhi syarat melalui UI.
- Menghapus perangkat berstatus `REJECTED` melalui UI.
- Memproses perpindahan perangkat.
- Melihat histori binding dan otorisasi.

Aturan:
- Binding harus mengikat product_id, tenant_id, dan device_id.
- Aktivasi perangkat baru memerlukan otorisasi Admin App.
- Restore backup tidak melewati proses otorisasi perangkat.
- Batas jumlah perangkat mengikuti kebijakan paket/produk.
- **Pemulihan perangkat `REVOKED`**:
  - Dapat dipulihkan langsung melalui UI Device Registry tanpa memerlukan QR Request atau QR Response baru.
  - Wajib mempertahankan identitas lama secara utuh (`device_id`, fingerprint / public key SPKI, `product_id`, `tenant_id`, dan binding record lama).
  - Wajib memvalidasi kelayakan lisensi/langganan, kuota `max_devices`, status produk/tenant aktif, serta konsistensi identitas sebelum pemulihan dijalankan; jika tidak memenuhi syarat, pemulihan ditolak.
  - Perubahan status dicatat dalam `device_binding_history` dan `audit_events` dalam transaksi atomik; seluruh riwayat revoke sebelumnya tidak boleh dihapus.
- **Penghapusan perangkat `REJECTED`**:
  - Hanya perangkat berstatus `REJECTED` yang boleh dihapus dari daftar perangkat melalui UI, dan wajib menggunakan dialog konfirmasi eksplisit serta autentikasi ulang.
  - Setelah dihapus, perangkat dengan identitas instalasi (`device_id`) yang sama boleh mengajukan pendaftaran baru (`PENDING`) melalui QR Request berikutnya.
  - Penghapusan tidak boleh menghapus data tenant, pembayaran/transaksi, lisensi, histori perangkat lain, ataupun catatan audit.
  - Audit penghapusan wajib dicatat dan histori audit fisik tidak boleh dihapus.

### 8.4 Paket dan Langganan
Fungsi:
- Membuat paket per produk.
- Menetapkan harga, durasi, dan entitlement.
- Mengelola demo, aktivasi, perpanjangan, perubahan paket, dan kedaluwarsa.
- Melihat histori perubahan langganan.

Aturan:
- Paket terikat ke produk.
- Entitlement adalah capability yang eksplisit, bukan sekadar label paket.
- Perpanjangan memakai valid_until absolut.
- Perpanjangan sebelum expired menambahkan durasi ke sisa masa aktif.
- Retry atau pemindaian ulang tidak boleh menggandakan masa aktif.
- Kebijakan grace period dan demo ditetapkan per produk; jangan menyalin aturan POS ke Laundry tanpa keputusan produk.

### 8.5 Pembayaran
Fungsi:
- Mencatat pembayaran manual.
- Mencatat metode, nominal, tanggal, referensi, dan bukti.
- Memverifikasi pembayaran.
- Menghubungkan pembayaran dengan produk, tenant, paket, dan periode.
- Melihat histori pembayaran.

Aturan:
- Tidak ada payment gateway pada MVP.
- Pembayaran belum sah sebelum diverifikasi administrator.
- Penerbitan lisensi berbayar memerlukan pembayaran terverifikasi atau kebijakan otorisasi khusus yang tercatat.
- Payment record dan license issuance record merupakan entitas terpisah.
- Histori pembayaran tidak dihapus.
- Demo tidak boleh dicatat sebagai pembayaran.

### 8.6 QR Issuer
Fungsi:
- Memindai QR Request.
- Mengidentifikasi product_id dan versi kontrak.
- Memilih adapter produk yang sesuai.
- Memvalidasi request.
- Menampilkan ringkasan tenant/perangkat dan tindakan yang diizinkan.
- Menerbitkan QR Response bertanda tangan.

Validasi minimum:
- Struktur payload dan versi protokol.
- Product ID terdaftar dan adapter aktif.
- Tenant terdaftar dan terkait dengan produk.
- Device binding dan status perangkat.
- Challenge dan waktu kedaluwarsa.
- Request identity dan replay/idempotency.
- Status langganan, paket, dan entitlement.
- Kebijakan aktivasi/perpindahan perangkat.

Aturan:
- Jangan mempercayai product_id yang tidak tervalidasi.
- Signature response harus mengikat seluruh konteks request dan keputusan.
- Request kedaluwarsa, replay, salah produk, salah tenant, atau salah perangkat ditolak.
- Kegagalan signing tidak boleh menghasilkan QR sukses.
- QR hanya media pertukaran data, bukan bukti pembayaran.
- Adapter Laundry tetap nonaktif sampai kontrak QR Laundry tersedia dan diverifikasi.

### 8.7 License Management
Fungsi:
- Menerbitkan lisensi.
- Mengaktifkan demo sesuai kebijakan produk.
- Memperpanjang lisensi.
- Mengubah paket dan entitlement.
- Menangguhkan atau mencabut lisensi.
- Melihat sequence dan histori penerbitan.

Aturan:
- Lisensi mengikat license_id, product_id, tenant_id, device_id, plan, entitlement, masa berlaku, sequence, schema version, key_id, dan signature.
- Sequence harus meningkat; rollback ditolak.
- Aplikasi produk memverifikasi signature dengan public key tepercaya.
- Private signing key tidak pernah disimpan di aplikasi pelanggan.
- QR response idempotent.
- Revocation pada perangkat offline tidak dijanjikan instan.
- Kebijakan offline/expiry harus jelas per produk.

### 8.8 Audit Ledger
Fungsi:
- Mencatat tindakan administratif penting.
- Menyimpan aktor, waktu, objek, alasan, hasil, dan referensi.
- Mencatat registrasi, perubahan paket, pembayaran, penerbitan lisensi, pencabutan, dan recovery.
- Menyediakan pencarian histori.

Aturan:
- Audit append-oriented; tidak dapat diedit/dihapus melalui UI normal.
- Mutasi administratif penting harus menghasilkan audit.
- Secret, PIN, private key, dan data autentikasi tidak dicatat.
- Operasi gagal yang sensitif tetap dicatat sesuai kebijakan keamanan.

### 8.9 Backup dan Recovery
Fungsi:
- Backup lokal.
- Ekspor backup terenkripsi.
- Restore dari backup.
- Validasi integritas dan versi schema.
- Recovery perangkat administrator.

Model pemulihan identitas Administrator:
1. Backup database `SBADM-BKP` memulihkan data dan histori, tetapi tidak memuat private signing key.
2. Untuk kunci recoverable, pemilik membuat file cadangan terpisah `SBADM-KEY` yang terenkripsi dan terautentikasi.
3. Pada perangkat pengganti, `SBADM-KEY` yang valid memulihkan pasangan kunci yang sama; `key_id`, public key, dan fingerprint harus tetap identik. Pemulihan ini tidak membuat identitas baru.
4. Kunci legacy non-exportable yang hanya berada di Android Keystore tidak dapat dipindahkan melalui `SBADM-BKP` atau `SBADM-KEY`.
5. Jika tidak ada cadangan `SBADM-KEY` yang valid, perangkat pengganti membuat Administrator Signing Key recoverable baru. Aktivasi otoritas baru wajib mendapat Root authorization yang sah.
6. Root authorization lintas perangkat tetap [TERHALANG] sampai Root public key tepercaya dan format/protokol otorisasi resmi tersedia; tidak boleh ada aktivasi melalui bypass.
7. Aktivasi dan perubahan otoritas harus divalidasi serta dicatat pada audit.

Aturan:
- Jangan menganggap menyalin database memulihkan private key.
- Jangan mengklaim kunci legacy non-exportable dapat dipulihkan dari backup.
- Backup database dan cadangan signing key adalah dua artefak berbeda.
- Backup rusak, tidak lengkap, atau tidak kompatibel ditolak.
- Recovery identitas baru tidak boleh melewati Root authorization.
- Root Key tidak digunakan untuk signing lisensi harian.

## 9. Model Keamanan dan Kunci

Hierarki kunci:
- **Root Signing Key:** offline; mengotorisasi Administrator Signing Key, recovery, dan rotasi otoritas.
- **Administrator Signing Key:** digunakan Admin App untuk signing response/lisensi; dilindungi Android Keystore.
- **Product Verification Public Key:** public key/chain yang dipakai aplikasi produk untuk verifikasi signature.

Aturan:
- Private key tidak pernah ditanam pada aplikasi pelanggan.
- Root Key tidak disimpan sebagai secret operasional harian pada database Admin App.
- Key memiliki key_id dan status lifecycle.
- Rotasi key harus mempertahankan kemampuan verifikasi selama masa transisi yang disetujui.
- Format sertifikat, algoritma, dan serialisasi final ditentukan pada Fase 2/3 setelah tinjauan keamanan.
- PIN administrator wajib.
- Biometrik opsional.
- Autentikasi ulang diperlukan untuk tindakan sensitif.
- Percobaan PIN dibatasi.
- Operasi sensitif menggunakan prinsip default-deny.

## 10. Alur Pengguna Utama

### 10.1 Registrasi Produk
Product Registry → Tambah produk → Tetapkan product_id → Tetapkan adapter dan versi kontrak → Validasi konfigurasi → Aktifkan status integrasi jika siap.

### 10.2 Registrasi Tenant
Aplikasi produk membuat dan menyimpan tenant_id UUID yang stabil saat pemilik mendaftarkan usaha → aplikasi produk mengirim QR Request yang memuat product_id + tenant_id → Admin App memvalidasi request lalu membuat/resolve record tenant pusat dengan centralBusinessId internal → Admin App menyimpan pemetaan tenant_id produk ke centralBusinessId. Admin App tidak membuat atau mengganti tenant_id milik aplikasi produk.

### 10.3 Aktivasi Perangkat melalui QR
Aplikasi produk membuat QR Request → Admin memindai → Adapter memvalidasi → Admin memeriksa tenant/perangkat dan kebijakan → Admin mengotorisasi → QR Response ditandatangani → Aplikasi produk memindai dan memverifikasi response.

### 10.4 Pembayaran dan Perpanjangan
Pilih tenant → Periksa paket/langganan → Catat pembayaran → Verifikasi manual → Tetapkan paket/periode → Terbitkan lisensi/QR Response → Catat audit dan issuance ledger.

### 10.5 Recovery Administrator
Siapkan Root Key offline → Perangkat baru membuat key → Root Key mengotorisasi key baru → Restore backup → Validasi integritas dan histori → Aktifkan perangkat administrator baru → Audit recovery.

### 10.6 Pemulihan Perangkat REVOKED
Buka Device Registry → Pilih perangkat berstatus `REVOKED` → Pilih aksi Pulihkan Perangkat (tanpa QR Request/Response baru) → Sistem memvalidasi identitas, binding lama, status produk/tenant, serta kelayakan lisensi dan kuota → Jika tidak memenuhi syarat, pemulihan ditolak dengan alasan jelas → Jika memenuhi syarat, masukkan alasan dan autentikasi ulang PIN → Konfirmasi → Status perangkat kembali `ACTIVE` dengan `device_id`, fingerprint, `product_id`, `tenant_id`, dan binding lama tetap sama → Catat histori baru di `device_binding_history` dan `audit_events` tanpa menghapus riwayat revoke sebelumnya.

### 10.7 Penghapusan Perangkat REJECTED
Buka Device Registry → Pilih perangkat berstatus `REJECTED` → Pilih aksi Hapus Perangkat → Dialog konfirmasi menampilkan identitas perangkat dan konsekuensi penghapusan → Masukkan alasan dan autentikasi ulang PIN → Sistem memvalidasi status `REJECTED` serta memastikan tidak ada lisensi atau relasi perangkat lain yang terikat → Hapus perangkat `REJECTED` dari daftar perangkat aktif sambil tetap menyimpan data tenant, transaksi, lisensi, histori perangkat lain, dan seluruh `audit_events` (termasuk audit penghapusan) → Perangkat dengan identitas instalasi yang sama kini dapat mengajukan pendaftaran baru melalui QR Request.

## 11. Prinsip Operasional

- Offline-first.
- Tidak memerlukan server pusat pada MVP.
- QR dua arah merupakan kanal pertukaran awal.
- Satu perangkat administrator utama.
- Tidak ada payment gateway.
- Mutasi penting harus atomik dan idempotent.
- Data historis tidak dihapus otomatis.
- Waktu kontrak menggunakan UTC.
- Data antarproduk dan tenant wajib terisolasi.
- Kegagalan harus aman (fail-closed) untuk penerbitan lisensi/signature.
- Aplikasi produk tetap dapat beroperasi sesuai lisensi lokal dan kebijakan offline yang disetujui.

## 12. Di Luar Cakupan MVP

- Multi-admin aktif.
- Portal web pelanggan.
- Server pusat wajib.
- Sinkronisasi cloud otomatis.
- Payment gateway dan verifikasi bank otomatis.
- Remote kill instan pada perangkat offline.
- Pemulihan private key lama hanya dari database.
- Operasional kasir POS atau operasional pesanan laundry di Admin App.
- Sistem reseller/distributor bertingkat.

## 13. Backlog V2

- Multi-admin dan delegasi kewenangan.
- Backend pusat opsional.
- Sinkronisasi antarperangkat administrator.
- Portal pelanggan.
- Payment gateway.
- Notifikasi jarak jauh.
- Dashboard analitik lintas produk.
- Pengelolaan reseller/mitra.
- Manajemen rotasi dan distribusi key terpusat berbantuan server.

## 14. Risiko dan Mitigasi

| Risiko | Mitigasi |
|---|---|
| Private key bocor | Android Keystore, Root Key offline, rotasi |
| QR replay | Challenge, expiry, request identity, ledger idempotensi |
| Lisensi lintas produk | product_id binding dan adapter |
| Lisensi lintas tenant | tenant_id binding |
| Lisensi lintas perangkat | device_id binding |
| Pembayaran palsu | Verifikasi manual sebelum penerbitan |
| Restore disalahgunakan | Validasi backup dan otorisasi ulang |
| Jam perangkat dimanipulasi | Last-known trusted time dan kebijakan revalidasi |
| Revocation tidak sampai | Expiry dan batas offline; tidak mengklaim instan |
| Kontrak Laundry belum siap | Adapter Laundry dinonaktifkan sampai kontrak diverifikasi |

## 15. Keputusan yang Ditunda ke Fase Teknis

[PENDING]
- Nama package dan namespace Admin App.
- Algoritma signature, canonical serialization, dan encoding QR final.
- Detail payload final QR Request/Response lintas produk.
- Sertifikat Root-to-Administrator dan format key rotation.
- Skema database, constraint, dan migrasi.
- Format backup terenkripsi dan recovery.
- Detail UI/UX, navigasi, dan autentikasi.
- Kode error dan kontrak adapter.
- Kebijakan paket, demo, grace period, dan offline expiry khusus Laundry.
- Kontrak QR Laundry dan mapping entitlement Laundry.
- Strategi uji integrasi perangkat fisik.

## 16. Kriteria Selesai Fase 1

- Sembilan modul MVP tercakup.
- POS Parfum ditetapkan sebagai baseline integrasi QR pertama.
- Laundry dicatat sesuai bukti yang tersedia; tidak diasumsikan telah memiliki QR.
- Kekurangan Laundry dilengkapi sebagai keputusan Admin App, bukan dengan mengubah repo Laundry.
- Identitas product, tenant, dan device dibedakan.
- Model Root Key dan Administrator Signing Key ditetapkan.
- User flow, batas MVP, backlog V2, dan risiko terdokumentasi.
- Semua keputusan teknis yang belum final ditandai [PENDING].


## 8.2-A Pemulihan Tenant CLOSED [ADMIN-DECISION]

- Tenant berstatus `CLOSED` dapat dibuka kembali hanya melalui tindakan khusus Admin pada detail Tenant Registry; bukan melalui QR Request dan bukan melalui perubahan status umum.
- Pemulihan wajib meminta autentikasi ulang PIN dan alasan yang tidak kosong.
- Pemulihan hanya mengubah status tenant `CLOSED` menjadi `ACTIVE`; `tenant_id`, `centralBusinessId`, `product_id`, `customer_model`, dan identitas tenant tidak boleh berubah.
- Riwayat penutupan tidak dihapus. Catat perubahan status sebelum/sesudah sebagai audit event `TENANT_REOPENED` dengan alasan dan aktor Admin.
- QR Request untuk tenant CLOSED harus ditolak dengan status/error yang jelas sampai Admin menyelesaikan pemulihan secara eksplisit. QR tidak boleh membuka tenant otomatis.
- Setelah tenant ACTIVE, pendaftaran perangkat baru tetap melewati seluruh validasi binding, identitas kunci, lisensi/langganan, entitlement, dan kuota; pembukaan tenant bukan pemberian otorisasi perangkat.
- Tenant CLOSED tetap tampil sebagai label UI/laporan `Ditutup`.
