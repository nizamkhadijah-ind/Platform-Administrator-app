# 08 — TEST CHECKLIST
# PLATFORM ADMINISTRATOR APP

**Status:** Baseline skenario pengujian — Fase 4  
**Jenis:** Unit, database/integration, UI, security, physical-device, end-to-end  
**Aturan:** Hasil hanya dinyatakan lulus jika test benar-benar dijalankan dan buktinya tersedia. AI Studio report tanpa output test bukan bukti CI.

## 1. Persiapan Pengujian

- [ ] Gunakan perangkat Android fisik target dan build debug yang sesuai.
- [ ] Pastikan applicationId/namespace Admin App sudah diputuskan dan berbeda dari produk.
- [ ] Catat versi aplikasi, Android, database version, commit SHA, dan perangkat.
- [ ] Gunakan data uji sintetis; jangan memakai PIN, bukti pembayaran, atau key produksi.
- [ ] Uji mode pesawat/offline untuk seluruh fungsi lokal.
- [ ] Pastikan test signing key terisolasi dan tidak masuk release.
- [ ] Siapkan fixture database untuk migration dan file backup uji.
- [ ] Kontrak QR/signature/backup yang masih pending tidak boleh dinyatakan lulus produksi hanya dengan mock.

## 2. Checklist per Roadmap Task

### TC-00 — Android Project Foundation (T00)
- [ ] Gradle sync berhasil.
- [ ] Debug APK berhasil dibangun dan dipasang di perangkat fisik.
- [ ] Aplikasi terbuka tanpa crash dan Compose root tampil.
- [ ] Package/applicationId bukan milik POS atau Laundry.
- [ ] Build config/repository tidak memuat secret.
- [ ] Unit test runner dan instrumented/UI test runner dapat menjalankan minimal satu smoke test.

### TC-01 — Room Database and Migration (T01)
- [ ] Database dibuat pertama kali tanpa crash.
- [ ] Semua 17 tabel dan kolom sesuai schema.
- [ ] Foreign key menolak referensi orphan.
- [ ] Unique constraint menolak product_id/tenant_id/payment_id duplikat.
- [ ] Index minimum tersedia.
- [ ] Seed POS_PARFUM dan LAUNDRY_MANAGEMENT sesuai status integrasi.
- [ ] Migration fixture versi sebelumnya mempertahankan data.
- [ ] Build produksi tidak memakai destructive migration.

### TC-02 — Domain and Repository (T02)
- [ ] Product/tenant/device dengan binding benar diterima.
- [ ] Tenant dengan product mismatch ditolak.
- [ ] STANDARD_SUBSCRIPTION tidak dapat membuat credit lot/consume credit.
- [ ] PERFUME_PARTNER_CREDIT tidak dapat aktivasi subscription SaaS Laundry.
- [ ] Credit expiry 12 bulan kalender dihitung benar pada akhir bulan/leap year.
- [ ] FEFO memilih lot dengan expiry terdekat; tie-break received_at.
- [ ] Saldo kredit tidak pernah negatif.
- [ ] Semua fungsi inti tetap berjalan dalam mode pesawat.

### TC-03 — Audit Ledger (T03)
- [ ] Mutasi sukses menghasilkan audit event.
- [ ] Mutasi gagal sensitif tercatat sesuai kebijakan.
- [ ] Audit mencatat actor/action/entity/outcome/time/reason secara benar.
- [ ] Audit tidak menyimpan PIN/password/private key/token/bukti lengkap.
- [ ] UI/domain normal tidak dapat mengedit atau menghapus event.
- [ ] Kegagalan audit pada mutasi kritis membatalkan transaksi.

### TC-04 — Administrator Lock and Key Abstraction (T04)
- [ ] PIN valid membuka aplikasi.
- [ ] PIN salah menambah failed_attempts.
- [ ] Throttling/lockout aktif setelah ambang.
- [ ] PIN tidak tersimpan sebagai plaintext.
- [ ] Biometrik opsional tidak menjadi jalur bypass recovery.
- [ ] Private key tidak dapat dibaca/diekspor melalui API aplikasi.
- [ ] Signing unavailable menghasilkan error dan tidak menghasilkan signature/QR sukses.
- [ ] Tidak ada debug/fake key pada release artifact.
- [ ] Root authorization palsu/invalid ditolak.
- [ ] First run mendeteksi bootstrap belum selesai; bootstrap hanya dapat dilakukan satu kali.
- [ ] PIN dan konfirmasi tidak cocok ditolak; PIN plaintext tidak pernah disimpan.
- [ ] App Lock muncul setelah aplikasi dibuka ulang/restart; PIN benar membuka akses.
- [ ] Ubah PIN memerlukan autentikasi ulang dan PIN baru berlaku setelah commit.
- [ ] Lupa PIN tidak menyediakan bypass/reset lokal; recovery memerlukan Root authorization.
- [ ] Generate/activate/retire/revoke key memperbarui metadata dan audit; public key dapat diekspor tanpa private key.
- [ ] Kegagalan bootstrap/key creation tidak meninggalkan status setengah aktif.

### TC-05 — Product Registry (T05)
- [ ] POS_PARFUM dan LAUNDRY_MANAGEMENT tersedia setelah seed.
- [ ] Tambah produk dengan product_id baru berhasil.
- [ ] Product ID duplikat ditolak.
- [ ] Product ID tidak dapat diubah setelah memiliki histori.
- [ ] Nonaktifkan produk mempertahankan tenant dan histori.
- [ ] Laundry menunjukkan DISABLED_PENDING_CONTRACT dan QR tidak dapat diterbitkan.
- [ ] Status produk dan integration_status tidak tertukar.

### TC-06 — Tenant Registry (T06)
- [ ] QR Request POS memuat tenant_id UUID yang sebelumnya dibuat dan disimpan oleh aplikasi POS; Admin App mempertahankan nilai persis tanpa membuat/menggantinya.
- [ ] Saat QR Request valid pertama kali diproses, Admin App membuat centralBusinessId internal dan menyimpan pemetaan ke pasangan product_id + tenant_id.
- [ ] Request ulang dengan product_id + tenant_id yang sama me-resolve record tenant yang sama secara idempotent, tanpa membuat centralBusinessId atau tenant baru.
- [ ] Tenant terikat ke satu product_id; tenant_id dari POS tidak tertukar atau digabung dengan tenant produk lain.
- [ ] Form Laundry menawarkan STANDARD_SUBSCRIPTION dan PERFUME_PARTNER_CREDIT.
- [ ] Model tidak valid untuk produk ditolak.
- [ ] Tenant lintas produk tidak digabung otomatis.
- [ ] Perubahan customer_model setelah histori subscription/credit/issuance ditolak tanpa migrasi eksplisit.
- [ ] Detail tenant menampilkan hak yang sesuai customer_model.

### TC-07 — Device Registry (T07)
- [ ] Register device dengan binding cocok berhasil.
- [ ] Duplikasi tuple product_id/tenant_id/device_id ditangani idempotent.
- [ ] Binding silang produk/tenant ditolak.
- [ ] Suspend/revoke memerlukan alasan dan autentikasi ulang.
- [ ] Setiap perubahan status menambah device_binding_history dan audit.
- [ ] Device revoked tidak otomatis diotorisasi ulang.
- [ ] Restore database tidak mengotorisasi perangkat baru.
- [ ] Transfer source ACTIVE ke target valid mencabut source, mengotorisasi target, dan membuat history kedua sisi + audit.
- [ ] Transfer ke target yang sudah terikat tenant lain ditolak tanpa mutasi.
- [ ] Transfer yang melampaui max_devices/entitlement ditolak.
- [ ] Simulasikan kegagalan di tengah transfer: seluruh perubahan rollback.
- [ ] Request berikutnya dari source lama ditolak; histori menghubungkan source dan target.

#### TC-07A — Pemulihan Perangkat REVOKED & Penghapusan Perangkat REJECTED (T07-A)
- [ ] **Pemulihan `REVOKED` berhasil:** perangkat `REVOKED` pada tenant dengan produk/tenant aktif dan langganan/kuota `max_devices` memenuhi syarat dapat dipulihkan melalui UI tanpa QR Request/Response baru.
- [ ] Pemulihan mempertahankan `devices.id`, `device_id`, `signing_public_key_spki_b64`/fingerprint, `product_id`, dan `tenant_id` tetap sama persis.
- [ ] Pemulihan mencatat entri baru `REACTIVATED` di `device_binding_history` dan event `DEVICE_RECOVERED` di `audit_events`; riwayat `REVOKED` sebelumnya di `device_binding_history`, `revoked_at`, dan `audit_events` tetap utuh dan tidak dihapus.
- [ ] **Penolakan pemulihan `REVOKED`:** pemulihan ditolak secara fail-closed (status tetap `REVOKED`, tanpa riwayat aktivasi baru) jika langganan tidak aktif/expired, kuota `max_devices` penuh, produk atau tenant nonaktif, model pelanggan tidak mendukung kuota, terdapat konflik binding `device_id`, alasan kosong, atau re-auth PIN gagal.
- [ ] **Penolakan & penghapusan `REJECTED`:** perangkat `PENDING` dapat ditandai `REJECTED` dengan alasan, re-auth PIN, binding history, dan audit; tombol Hapus Perangkat hanya tampil untuk status `REJECTED`.
- [ ] Penghapusan `REJECTED` melalui UI wajib menampilkan dialog konfirmasi yang menyebut identitas perangkat dan konsekuensinya; membatalkan dialog tidak mengubah data.
- [ ] Penghapusan ditolak untuk perangkat berstatus `PENDING`, `ACTIVE`, `SUSPENDED`, atau `REVOKED`, serta ditolak jika masih terhubung ke `license_records` atau referensi transfer perangkat lain.
- [ ] Penghapusan `REJECTED` yang sah tidak menghapus data tenant, pembayaran/transaksi, `license_records`, `issuance_requests`, histori perangkat lain, maupun catatan `audit_events` secara fisik; event audit penghapusan (`DEVICE_DELETED`) tercatat dan tetap dapat dicari di Audit UI.
- [ ] **Pendaftaran ulang pasca penghapusan:** setelah perangkat `REJECTED` dihapus, QR Request baru dengan `device_id` (identitas instalasi) yang sama dapat mengajukan pendaftaran baru dan tercatat sebagai perangkat `PENDING` baru tanpa konflik duplikasi, sementara histori audit penolakan & penghapusan sebelumnya tetap tersedia.
- [ ] **State UI:** tombol aksi disabled saat submit berlangsung (`loading`), error pemulihan/penghapusan tampil aman tanpa stack trace, dan detail beralih ke empty state / daftar setelah perangkat `REJECTED` dihapus.

### TC-08 — Plans and Subscriptions (T08)
- [ ] Paket dapat dibuat dan divalidasi.
- [ ] Entitlement unik per plan.
- [ ] Paket nonaktif tidak dapat dipakai aktivasi baru.
- [ ] Subscription hanya untuk tenant model subscription.
- [ ] Laundry STANDARD_SUBSCRIPTION dapat memakai subscription SaaS.
- [ ] Laundry PERFUME_PARTNER_CREDIT ditolak pada aktivasi subscription.
- [ ] Demo/grace mengikuti konfigurasi produk, bukan angka hardcode POS.
- [ ] Perpanjangan sebelum expiry menambahkan durasi dari valid_until.
- [ ] Perpanjangan setelah expiry memakai waktu aktivasi baru.
- [ ] Retry command tidak menggandakan masa aktif.
- [ ] Perubahan paket tidak mengubah snapshot lisensi historis.
- [ ] Uji transisi TRIAL ke ACTIVE/GRACE/EXPIRED berdasarkan waktu dan kebijakan produk.
- [ ] Uji SUSPENDED/CANCELLED serta larangan aktivasi/issuance yang tidak eligible.
- [ ] Evaluasi expiry/grace berulang tidak menggandakan event atau mengubah tanggal secara keliru.
- [ ] Plan/entitlement change mencatat before/after di audit dan berlaku hanya pada issuance baru.
- [ ] Uji perpanjangan tepat sebelum, tepat pada, dan setelah valid_until.

### TC-09 — Manual Payment and Allocation (T09)
- [ ] Record payment nominal positif berhasil.
- [ ] Nominal nol/negatif ditolak.
- [ ] Bukti pembayaran tersimpan melalui URI privat/SAF.
- [ ] Status awal tidak dianggap VERIFIED.
- [ ] Verify/reject membutuhkan autentikasi ulang.
- [ ] Pembayaran belum VERIFIED tidak dapat dialokasikan untuk aktivasi berbayar.
- [ ] Total alokasi tidak melebihi amount VERIFIED.
- [ ] Retry verify tidak membuat alokasi ganda.
- [ ] Payment tidak otomatis membuat license issuance.
- [ ] Bukti pembayaran/secret tidak masuk log.

### TC-10 — Credit Lots and Ledger (T10)
- [ ] Grant lot hanya untuk PERFUME_PARTNER_CREDIT.
- [ ] Grant lot untuk STANDARD_SUBSCRIPTION ditolak.
- [ ] Expiry 12 bulan kalender dihitung dari received_at.
- [ ] FEFO mengonsumsi lot dengan expiry paling dekat.
- [ ] Ledger consume bersifat idempotent.
- [ ] Saldo lot tidak menjadi negatif.
- [ ] Adjustment/reversal memerlukan reason dan audit.
- [ ] Credit lot/ledger tidak mengubah subscription atau license period.
- [ ] Poin loyalitas tidak muncul sebagai credit lot.
- [ ] Rekonsiliasi Laundry tidak aktif sebelum signed evidence contract tersedia.

### TC-11 — Shared License Core and POS Adapter (T11 / M7-04B)
- [ ] License binding cocok dengan product/tenant/device (`product_id` wire `pos-parfum-refill` terikat ke `POS_PARFUM`, dan `tenant_id` POS dipertahankan persis tanpa diganti `centralBusinessId`).
- [ ] Sequence meningkat dan rollback ditolak.
- [ ] Request yang sama tidak menghasilkan issuance/sequence ganda (idempotent retry mengembalikan wire & sequence yang sama).
- [ ] Expired/replay request ditolak.
- [ ] Adapter disabled atau `VerifiedPosTrustedKeyProvisioningGate` belum terverifikasi / mismatch menolak issuance secara fail-closed (`ADAPTER_UNAVAILABLE` / `SIGNING_UNAVAILABLE`).
- [ ] Signing gagal me-rollback license record, request state, dan audit transaction.
- [ ] `IssuePosQrResponseUseCase.computeRequestDigest` identik dengan `PosParfumAdapter.computeRequestDigest` untuk `POS_V2` (17 field) dan tidak tercampur dengan v1 (11 field).
- [ ] Plaintext `catalog_key_b64` ditolak fail-closed pada seluruh jalur produksi; retry idempotent `POSQR-RES|v2|` mengembalikan `catalogEnvelope` yang konsisten.
- [ ] Canonical payload `POSQR-RES|v1|` / `v2` memakai length-prefixed UTF-8 dan signature ECDSA P-256 `SHA256withECDSA` DER terverifikasi dengan X.509 SPKI tanpa kebocoran private key.
- [ ] `VerifiedPosTrustedKeyProvisioningGate` menolak attestation kosong, `key_id`/fingerprint/SPKI/algoritma mismatch, serta private key tidak tersedia; attestation valid bertahan setelah restart; rotasi key mempertahankan histori key lama dan memblokir key baru sampai re-verifikasi.
- [ ] `ProductRegistryPolicy` menolak `POS_PARFUM` `ENABLED` bila salah satu prasyarat gagal, hanya mengizinkan bila seluruh prasyarat lulus, dan tetap mengunci `LAUNDRY_MANAGEMENT` = `DISABLED_PENDING_CONTRACT`.
- [ ] `BindPosTenantAndDeviceFromQrUseCase` mencatat audit kegagalan (`POS_QR_BINDING_REJECTED`) saat `deviceSigningPublicKeySpkiB64` mismatch.
- [ ] Laundry adapter tetap disabled; tidak ada issuance Laundry.
- [ ] Eligibility recheck menolak tenant/device/product nonaktif, subscription tidak eligible, batas perangkat terlampaui, atau key tidak aktif.
- [ ] Snapshot entitlement pada license record tidak berubah setelah plan diedit.
- [ ] Kegagalan audit dalam transaksi issuance membatalkan issuance.
- [ ] Verifikasi QR Response aktual oleh build RELEASE `nizamkhadijah-ind/Pos-parfum-refil` yang mem-pin `adm-5633038704d0`; lakukan pengujian end-to-end pada perangkat fisik sebelum menyatakan interoperabilitas produksi lulus.

### TC-12 — QR Issuer UI and Camera (T12 / M7-04A, M7-04B & M7-04C)
- [ ] Scan QR valid offline berhasil.
- [ ] QR malformed/oversized/unsupported version ditolak.
- [ ] QR expired/replay ditolak dengan pesan jelas.
- [ ] Product/tenant/device mismatch ditolak.
- [ ] Ringkasan request tampil sebelum tindakan admin dan menyatakan bahwa "QR valid" hanya untuk QR Request (bukan aktivasi lisensi).
- [ ] UI menampilkan pemisahan 6 tahap status secara eksplisit: validitas QR Request, status integrasi produk, registrasi/resolve tenant, binding perangkat, kesiapan penerbitan, dan signing/penyimpanan issuance.
- [ ] Registrasi/resolve tenant & binding perangkat `POS_PARFUM` dari `POSQR-REQ|v2|` mempertahankan `tenant_id` POS persis, membuat `centralBusinessId` internal secara idempotent, menegakkan kuota `max_devices`, menolak `SUSPENDED`/`REVOKED` tanpa auto-aktivasi, dan mengotorisasi perangkat `PENDING` via PIN reauth.
- [ ] Adapter Laundry menampilkan integrasi belum tersedia (`DISABLED_PENDING_CONTRACT`) tanpa tombol registrasi, binding, otorisasi, maupun penerbitan/signing.
- [ ] Adapter POS menampilkan alasan blokir spesifik dalam bahasa Indonesia (bukan sekadar `DISABLED`) dan tidak menampilkan `ENABLED` sebelum pemeriksaan selesai.
- [ ] Security Settings menampilkan ekspor X.509 SPKI Base64/PEM/fingerprint + tombol salin + peringatan rebuild POS untuk `adm-5633038704d0`, serta form verifikasi trusted key POS dengan PIN re-auth.
- [ ] Izin kamera ditolak ditangani tanpa crash.
- [ ] Kamera tidak tersedia memiliki error/fallback yang jelas.
- [ ] QR Response bitmap dan wire teks hanya tampil setelah PIN reauth, signing, dan commit sukses.
- [ ] Scan ulang request tidak menggandakan hak.

### TC-13 — License Management and Dashboard (T13)
- [ ] Daftar/detail lisensi menampilkan status, sequence, expiry, key_id dan binding.
- [ ] Suspend/revoke meminta alasan dan autentikasi ulang.
- [ ] Perubahan status tercatat di audit.
- [ ] Histori issuance tidak dapat diedit/dihapus.
- [ ] Beranda menghitung data lokal dengan benar dengan urutan ringkas: Header `Beranda`, `"Data tersimpan di perangkat"`, Ringkasan Registrasi (`Produk`, `Usaha Terdaftar`, `Perangkat`), `Perlu Perhatian` (aktivasi menunggu diproses, pembayaran menunggu verifikasi, langganan bermasalah, lisensi ditangguhkan — menampilkan `0` bila belum ada dan membuka halaman tujuan beserta filter yang sesuai), `Aktivitas Terbaru` (maks. 3 item aktual + `Lihat Semua`), dan `Akses Cepat` (`Aktivasi`, `Produk`).
- [ ] Rincian status lengkap (`Status Lisensi`, `Status Langganan`, `Status Pembayaran`, `Status Kredit`) tidak lagi tampil di Beranda dan tersedia di halaman modul masing-masing (`Manajemen Lisensi`, `Kelola Langganan`, `Pembayaran & Alokasi`, `Kredit Mitra`).
- [ ] Beranda tidak menampilkan `"Offline-first (tanpa backend)"`, `"Langganan SaaS"`, atau status sinkronisasi server fiktif.
- [ ] Seluruh label status di UI memakai bahasa Indonesia sesuai `docs/04-UI-UX-DESIGN.md` dengan ikon + teks (bukan warna saja) sementara enum internal dan database tetap tidak berubah.
- [ ] Navigasi memakai Bottom Navigation pada HP (`< 840.dp`) dan Navigation Rail pada tablet (`>= 840.dp`) dengan urutan 5 menu: `Beranda`, `Aktivasi`, `Data Induk`, `Langganan`, `Lainnya` dan tetap terlihat di halaman utama, subkategori, daftar, detail, dan formulir (indikator aktif mengikuti kategori induk).
- [ ] Layout HP portrait/landscape dan tablet portrait/landscape tetap terbaca tanpa teks penting terpotong; tablet/layar lebar memakai dua kolom berpasangan untuk kartu `Perlu Perhatian`.
- [ ] Seluruh item `Perlu Perhatian`, `Lihat Semua`, `Akses Cepat` (`Aktivasi`, `Produk`), muat ulang, keamanan, dan kunci aplikasi berfungsi.
- [ ] State loading awal, refresh berlangsung, empty state, data tersedia, dan error/kegagalan database (`Coba Lagi`) tampil benar.
- [ ] Halaman Audit dapat mencari teks aman dan memfilter entity/action/outcome/rentang waktu.
- [ ] Pagination stabil; detail event menampilkan actor, waktu, objek, outcome, reason, dan before/after yang tersedia.
- [ ] Audit UI read-only; tidak ada aksi edit/delete.
- [ ] PIN, password, private key, token, dan bukti pembayaran lengkap tidak pernah tampil di Audit UI.
- [ ] Event perubahan product, tenant, device transfer, plan/subscription, payment, credit, license, key, bootstrap, recovery, backup/restore dapat ditemukan.
- [ ] Loading/empty/error state Audit dapat diuji.

### TC-14 — Backup, Restore, and Recovery (T14)
- [ ] Backup terenkripsi dapat diekspor melalui SAF.
- [ ] File backup dapat dipindahkan ke perangkat uji lain.
- [ ] Password/derived key tidak disimpan/log.
- [ ] Password salah ditolak.
- [ ] File rusak, terpotong, atau dimodifikasi ditolak.
- [ ] Schema/app version tidak kompatibel ditolak.
- [ ] Database aktif tidak berubah saat validasi/restore gagal.
- [ ] Restore valid berjalan dalam maintenance mode.
- [ ] Backup database (`SBADM-BKP`) tidak mengandung private key.
- [ ] Signing key recoverable (`adm-<12 hex SPKI SHA-256>`) dapat dicadangkan ke file terenkripsi `SBADM-KEY` melalui SAF dan dipulihkan dengan identitas (`key_id` & fingerprint) identik.
- [ ] Restore kunci menolak password salah, modifikasi 1 byte, key pair tidak cocok, dan fingerprint dimanipulasi tanpa mengubah key aktif.
- [ ] Kunci legacy non-exportable tidak dihapus/dimigrasi diam-diam dan ditandai belum memiliki cadangan yang dapat dipulihkan.
- [ ] Perangkat baru tanpa cadangan kunci lama membuat key baru.
- [ ] Root authorization valid diperlukan untuk aktivasi otoritas baru.
- [ ] Root authorization palsu/expired ditolak.
- [ ] Pemilik mengonfirmasi perangkat lama tidak digunakan lagi dan menonaktifkannya secara operasional sebelum aktivasi perangkat baru.
- [ ] UI menjelaskan bahwa aplikasi offline tidak dapat menjamin pencabutan teknis perangkat lama yang terputus; jangan mengklaim jaminan single-active-admin.
- [ ] Recovery lintas perangkat ditolak jika Root public key/protokol authorization belum tersedia.
- [ ] Histori pembayaran, lisensi, audit, device transfer, dan credit ledger tetap utuh.
- [ ] Recovery memperbarui key lifecycle/audit; PIN lama tidak dapat membuka otoritas baru kecuali kebijakan recovery menyatakan sebaliknya.


#### TC-14A — Keamanan Envelope dan Restore (tambahan wajib)
- [ ] Envelope memakai AES-256-GCM dan Argon2id tepat 19 MiB / 2 iterations / parallelism 1 / output 32 byte.
- [ ] Salt 16 byte, nonce 12 byte, authentication tag 16 byte; nonce baru untuk setiap enkripsi.
- [ ] Header envelope seluruhnya diautentikasi sebagai AAD.
- [ ] Magic/version/algorithm tidak dikenal, header >4 KiB, file >512 MiB, panjang tidak konsisten, integer overflow, trailing bytes, atau parameter KDF berbeda ditolak sebelum alokasi/dekripsi besar.
- [ ] Password salah dan perubahan satu bit pada header/ciphertext/tag ditolak.
- [ ] File terpotong, tambahan trailing bytes, dan field duplikat ditolak.
- [ ] Snapshot database mencakup transaksi committed di WAL; tidak ada backup inkonsisten akibat menyalin main DB saja.
- [ ] Schema/app version tidak kompatibel ditolak sebelum database aktif disentuh.
- [ ] SQLite `integrity_check` dan `foreign_key_check` wajib sukses sebelum restore.
- [ ] Simulasikan kegagalan pada dekripsi, validasi, maintenance mode, database close, swap, reopen, dan audit; database aktif harus tetap utuh atau dipulihkan dari rollback copy.
- [ ] File sementara/plaintext snapshot dibersihkan pada sukses, gagal, dan cancellation.
- [ ] Password, derived key, private key, dan plaintext backup tidak ditemukan di DB/log/backup output.

#### TC-14B — Recovery Perangkat Baru dan Batas Offline
- [ ] Jika tidak ada cadangan `SBADM-KEY` yang valid, perangkat baru membuat Administrator Signing Key recoverable baru melalui JCA; private key disimpan terenkripsi lokal dengan kunci pembungkus Android Keystore, dan kunci legacy non-exportable lama tidak dianggap dapat diekspor.
- [ ] Recovery ditolak jika Root public key tepercaya atau protokol authorization belum tersedia.
- [ ] Root authorization dengan signature salah, device identity berbeda, fingerprint public key berbeda, expired, authorization ID duplikat, atau replay ditolak.
- [ ] Pemilik mengonfirmasi perangkat lama tidak digunakan lagi dan telah dinonaktifkan secara operasional sebelum aktivasi perangkat baru.
- [ ] UI menjelaskan bahwa aplikasi offline tidak dapat mencabut perangkat lama yang sedang terputus dan tidak menjanjikan single-active-admin secara teknis.
- [ ] Recovery tidak dapat dilewati hanya dengan password backup atau PIN lokal.
- [ ] Restore lintas perangkat tidak dinyatakan PASS produksi selama Root authorization belum dapat diverifikasi dengan Root public key resmi.


### TC-15 — Final Hardening and Release Candidate (T15)
- [ ] Semua TC-00 sampai TC-14 yang applicable lulus.
- [ ] Build release berhasil dan dapat dipasang di perangkat fisik.
- [ ] Tidak ada debug key/mock signing/adapter bypass di release.
- [ ] Tidak ada secret di source, resource, BuildConfig, log, atau artefak.
- [ ] Aplikasi dapat dibuka dan menjalankan fungsi lokal tanpa internet.
- [ ] Upgrade dari versi sebelumnya mempertahankan data.
- [ ] App lock, kamera, penyimpanan file, rotasi layar, dan lifecycle diuji di HP/tablet.
- [ ] Tidak ada crash/ANR pada alur MVP.
- [ ] Identitas package dan versioning sesuai keputusan.
- [ ] Bukti commit, build, test, dan checklist rilis tersimpan.

## 3. Skenario End-to-End Lintas Modul

### E2E-01 — Registrasi Produk dan Tenant
- [ ] Seed/registrasi POS_PARFUM tersedia.
- [ ] Buat tenant dari aplikasi POS (tenant_id dibuat dan disimpan oleh POS), lalu tampilkan QR Request untuk registrasi/aktivasi.
- [ ] Scan QR Request tersebut di Admin App; pastikan Admin App membuat/resolve centralBusinessId dan mempertahankan tenant_id POS tanpa perubahan.
- [ ] Buat tenant Laundry model STANDARD_SUBSCRIPTION.
- [ ] Buat tenant Laundry model PERFUME_PARTNER_CREDIT.
- [ ] Pastikan setiap tenant terisolasi menurut product_id dan customer_model.

### E2E-02 — Pelanggan Umum Laundry
- [ ] Buat paket Laundry untuk model subscription.
- [ ] Catat pembayaran dan verifikasi.
- [ ] Alokasikan pembayaran dan aktifkan subscription.
- [ ] Pastikan tidak ada credit lot atau konsumsi kredit.
- [ ] Perpanjang dan pastikan masa aktif dihitung dengan benar.

### E2E-03 — Mitra Parfum Laundry
- [ ] Buat/grant credit lot untuk tenant mitra.
- [ ] Pastikan expiry 12 bulan kalender.
- [ ] Buat beberapa lot dengan expiry berbeda.
- [ ] Uji konsumsi FEFO pada domain test.
- [ ] Pastikan tenant tidak mendapat subscription SaaS sebagai pengganti kredit.
- [ ] Pastikan signed consumption reconciliation tetap terkunci sampai kontrak Laundry tersedia.

### E2E-04 — Pembayaran dan Lisensi POS
- [ ] Catat pembayaran POS.
- [ ] Pastikan pending tidak dapat mengaktifkan lisensi berbayar.
- [ ] Verifikasi pembayaran.
- [ ] Jalankan alur aktivasi sesuai kontrak POS yang telah diverifikasi.
- [ ] Scan QR Response di aplikasi POS uji dan verifikasi signature/binding/sequence.
- [ ] Scan ulang request tidak menambah masa aktif.
- [ ] Jika kontrak produksi belum tersedia, tandai skenario issuance sebagai BLOCKED, bukan PASS.

### E2E-05 — Device Revoke
- [ ] Daftarkan dan otorisasi device.
- [ ] Revoke dengan alasan dan autentikasi ulang.
- [ ] Pastikan history dan audit bertambah.
- [ ] Transfer otorisasi ke device pengganti; source revoked dan target active.
- [ ] Pastikan request baru dari device source ditolak dan target mengikuti binding baru.
- [ ] Uji pemulihan perangkat `REVOKED` saat lisensi/kuota memenuhi syarat (berhasil tanpa QR baru, identitas & riwayat revoke lama utuh) dan saat tidak memenuhi syarat (ditolak fail-closed).
- [ ] Uji penandaan `REJECTED`, penghapusan melalui dialog konfirmasi dengan audit tetap utuh, lalu pendaftaran ulang memakai `device_id` yang sama berhasil masuk sebagai `PENDING`.

### E2E-06 — Recovery Perangkat Administrator
- [ ] Buat backup terenkripsi.
- [ ] Simulasikan kehilangan perangkat lama.
- [ ] Buat Administrator Signing Key baru di perangkat pengganti.
- [ ] Otorisasi dengan Root Key offline.
- [ ] Restore database dan histori.
- [ ] Pastikan private key lama tidak diasumsikan tersedia.
- [ ] Pastikan otoritas baru hanya diaktifkan setelah perangkat lama dinyatakan tidak digunakan lagi, penonaktifan operasional dikonfirmasi, dan Root authorization diverifikasi.
- [ ] Catat bahwa perangkat lama yang offline tidak dapat dicabut secara teknis oleh perangkat baru; jangan menjadikan klaim single-active-admin sebagai acceptance yang dapat dibuktikan secara offline.

## 4. Matriks Kondisi Perangkat dan Offline

- [ ] Airplane mode: seluruh CRUD lokal tetap bekerja.
- [ ] Proses aplikasi dihentikan saat baca data: aplikasi pulih tanpa data korup.
- [ ] Proses dihentikan saat mutasi: transaksi rollback/commit konsisten, tidak ada sukses palsu.
- [ ] Storage hampir penuh/penuh: operasi file gagal aman.
- [ ] Izin kamera ditolak/permanen ditolak: tidak crash.
- [ ] Rotasi layar/recreate Activity: state penting tidak menggandakan mutasi.
- [ ] Aplikasi masuk background saat scan: kamera dilepas dengan benar.
- [ ] Jam perangkat berubah: kebijakan trusted time/expiry tidak melewati batas yang ditetapkan.
- [ ] Database terkunci/gagal: pesan error aman, tidak ada mutasi parsial.

## 5. Kriteria Rilis

Rilis MVP hanya dapat dinyatakan siap bila:
1. Semua task roadmap berstatus [LULUS].
2. Semua skenario yang relevan pada checklist lulus; skenario yang terhalang kontrak eksternal dicatat sebagai blocker rilis, bukan disamarkan.
3. Tidak ada Blocker/Critical keamanan, data, atau crash.
4. Build release dan uji perangkat fisik berhasil.
5. Backup/recovery dan pemulihan key telah diuji.
6. Identitas aplikasi dan kontrak integrasi produksi telah diverifikasi.
7. Bukti commit/build/test dapat ditelusuri.

## P2 — POS Catalog Key Device-Bound Provisioning

- [ ] First enrollment: request POS v2 dengan signature valid menghasilkan pairing code identik pada POS dan Admin.
- [ ] Pairing code berbeda: Admin membatalkan binding; tidak ada public key tersimpan dan tidak ada QR lisensi terbit.
- [ ] Pairing disetujui: Admin menyimpan SPKI/fingerprint dan status TRUSTED; private key tidak pernah keluar dari Android Keystore.
- [ ] Request berikutnya dengan signing key terikat dan ECDH request key valid diterima.
- [ ] Request dengan signing key berbeda, fingerprint palsu, atau signature perangkat invalid ditolak.
- [ ] Admin membungkus kunci AES-256 dengan ECDH P-256 + HKDF-SHA256 + AES-256-GCM; response ECDSA mencakup seluruh envelope.
- [ ] POS yang benar dapat membuka envelope; perangkat lain tidak dapat membuka envelope yang sama.
- [ ] Perubahan product/tenant/device/request/challenge/catalog version/asset hash/fingerprint pada AAD menyebabkan pembukaan gagal.
- [ ] Ciphertext, salt, IV, ephemeral public key, atau tag yang diubah menyebabkan gagal dan tidak menyimpan catalog key.
- [ ] Response replay, expired, sequence salah, atau challenge tidak cocok ditolak.
- [ ] Retry request yang sama idempotent dan envelope tetap dapat dibuka oleh request private key yang masih berlaku.
- [ ] Room migration menambahkan metadata public key tanpa menghapus data device, license, payment, atau audit.
- [ ] Pencarian repository dan hasil build memastikan tidak ada field `catalog_key_b64` plaintext pada jalur Release v2, tidak ada key di log/source atau APK POS; kunci hanya tersedia pada APK Administrator sesuai P2-A dan tidak ada fallback Debug.
- [ ] Build POS Release hanya dijalankan setelah interop test kedua repo lulus dan secret produksi dipasang secara aman.

## P2-A — Kunci Katalog Tertanam pada APK Administrator

- [ ] Build Release Administrator gagal tertutup jika secret `ADMIN_CATALOG_PRODUCTION_KEY_B64` tidak ada, Base64 malformed, atau hasil decode bukan tepat 32 byte.
- [ ] Build Release Administrator berhasil dengan secret valid dan aplikasi dapat menerbitkan envelope katalog untuk POS terikat.
- [ ] Kunci tidak muncul pada Git/source statis, log CI, output build, database, DataStore, SharedPreferences, backup, atau log runtime.
- [ ] Pemeriksaan APK memastikan kunci memang tersedia untuk fungsi penerbitan; risiko ekstraksi melalui reverse engineering dicatat sebagai risiko yang diterima, bukan dianggap mustahil.
- [ ] POS Actions secret `CENTRAL_CATALOG_PRODUCTION_KEY_B64` menghasilkan fingerprint kunci yang sama dengan metadata build Administrator.
- [ ] Kunci tidak pernah dikirim sebagai plaintext pada QR; envelope hanya dapat dibuka perangkat POS yang memiliki ECDH request private key terkait.
- [ ] Key length/fingerprint/version/hash mismatch, GCM tampering, wrong-device, replay, dan expiry ditolak fail-closed.
- [ ] Tidak ada lagi UI atau alur impor file provisioning envelope pada Administrator.


## P2-C — Satu QR Aktivasi dan Katalog

- [ ] P2C-01 — Parser menerima hanya request POS v2 dengan 18 field, urutan canonical tepat, signature valid, metadata katalog valid, dan expiry/challenge/replay sah.
- [ ] P2C-02 — Pairing code 8 digit dihitung identik dengan POS; mismatch membatalkan proses tanpa binding atau issuance.
- [ ] P2C-03 — Public key signing POS wajib P-256; Admin menyimpan SPKI pada `devices.signing_public_key_spki_b64`; fingerprint dihitung dari SPKI.
- [ ] P2C-04 — Key perangkat yang sudah terikat tidak dapat diganti melalui request biasa; key mismatch ditolak dan harus melalui transfer/re-enrollment eksplisit.
- [ ] P2C-05 — Database migration 1→2 menambahkan kolom SPKI tanpa menghapus device, license, payment, atau audit historis.
- [ ] P2C-06 — Dengan entitlement CENTRAL_CATALOG, Admin membentuk envelope ECDH/HKDF/AES-GCM v2 terikat pada metadata asset yang ditandatangani POS.
- [ ] P2C-07 — Tanpa entitlement CENTRAL_CATALOG, Admin mengirim response v1 tanpa envelope dan tanpa plaintext key; aktivasi normal tetap berjalan.
- [ ] P2C-08 — Response v2 memakai urutan 16 field lisensi + 8 field envelope; signature ECDSA mencakup seluruh canonical payload.
- [ ] P2C-09 — Admin menolak material key hilang, fingerprint key mismatch, recipient SPKI bukan P-256, atau metadata katalog tidak valid.
- [ ] P2C-10 — Idempotent retry request yang sama mengembalikan canonical response dan signature tersimpan yang sama; tidak membuat subscription duration atau sequence baru.
- [ ] P2C-11 — Snapshot issuance boleh menyimpan canonical payload Base64URL yang berisi ciphertext envelope, tetapi tidak boleh menyimpan plaintext catalog key.
- [ ] P2C-12 — Tidak ada `catalog_key_b64` plaintext pada response Release; tidak ada QR provisioning kedua, file import, atau public-key provisioning.
- [ ] P2C-13 — CI membuktikan build dan unit tests; keberhasilan build saja bukan bukti interoperabilitas E2E.
- [ ] P2C-14 — Uji fisik: Admin scan request POS → tampilkan pairing code → operator cocokkan → Admin issue response → POS menerapkan response.
- [ ] P2C-15 — Laundry tetap DISABLED_PENDING_CONTRACT dan tidak dapat menerbitkan response melalui adapter POS.


#### TC-06A — Pemulihan Tenant CLOSED (T06-A)
- [ ] QR inspect untuk tenant CLOSED menolak dengan error TENANT_CLOSED dan tidak mengubah data.
- [ ] Proses QR binding untuk tenant CLOSED menolak dengan error TENANT_CLOSED; tidak membuat device/issuance dan tidak membuka tenant otomatis.
- [ ] Aksi Buka Kembali hanya tersedia pada detail tenant CLOSED.
- [ ] Alasan kosong ditolak; PIN salah/lockout ditolak; status tetap CLOSED.
- [ ] Pemulihan berhasil mengubah CLOSED menjadi ACTIVE setelah PIN valid dan alasan terisi.
- [ ] tenant_id, centralBusinessId, product_id, customer_model, dan identitas tenant tetap sama.
- [ ] Audit TENANT_REOPENED memuat aktor, waktu, alasan, status sebelum CLOSED dan sesudah ACTIVE; PIN/secret tidak tersimpan.
- [ ] Simulasi kegagalan audit menyebabkan rollback status tenant.
- [ ] Tenant ACTIVE/SUSPENDED tidak dapat dipulihkan melalui use case khusus; ChangeTenantStatus umum tetap tidak dapat membuka CLOSED.
- [ ] Setelah tenant ACTIVE, QR Request valid dapat membuat device PENDING hanya jika binding, kunci, lisensi, entitlement, dan kuota lolos.
- [ ] Daftar, detail, filter, dan laporan menampilkan CLOSED sebagai label Indonesia “Ditutup”.
