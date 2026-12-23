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

### TC-05 — Product Registry (T05)
- [ ] POS_PARFUM dan LAUNDRY_MANAGEMENT tersedia setelah seed.
- [ ] Tambah produk dengan product_id baru berhasil.
- [ ] Product ID duplikat ditolak.
- [ ] Product ID tidak dapat diubah setelah memiliki histori.
- [ ] Nonaktifkan produk mempertahankan tenant dan histori.
- [ ] Laundry menunjukkan DISABLED_PENDING_CONTRACT dan QR tidak dapat diterbitkan.
- [ ] Status produk dan integration_status tidak tertukar.

### TC-06 — Tenant Registry (T06)
- [ ] Tenant baru mendapat tenant_id otomatis dan unik.
- [ ] Tenant terikat ke satu product_id.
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

### TC-11 — Shared License Core and POS Adapter (T11)
- [ ] License binding cocok dengan product/tenant/device.
- [ ] Sequence meningkat dan rollback ditolak.
- [ ] Request yang sama tidak menghasilkan issuance/sequence ganda.
- [ ] Expired/replay request ditolak.
- [ ] Adapter disabled menolak issuance.
- [ ] Signing gagal me-rollback license record, request state, dan audit transaction.
- [ ] QR Response tidak dibuat jika kontrak produksi belum diverifikasi.
- [ ] Payload POS diverifikasi terhadap fixture resmi POS sebelum production enablement.
- [ ] Laundry adapter tetap disabled.

### TC-12 — QR Issuer UI and Camera (T12)
- [ ] Scan QR valid offline berhasil.
- [ ] QR malformed/oversized/unsupported version ditolak.
- [ ] QR expired/replay ditolak dengan pesan jelas.
- [ ] Product/tenant/device mismatch ditolak.
- [ ] Ringkasan request tampil sebelum tindakan admin.
- [ ] Adapter Laundry menampilkan integrasi belum tersedia.
- [ ] Izin kamera ditolak ditangani tanpa crash.
- [ ] Kamera tidak tersedia memiliki error/fallback yang jelas.
- [ ] QR Response hanya tampil setelah signing dan commit sukses.
- [ ] Scan ulang request tidak menggandakan hak.

### TC-13 — License Management and Dashboard (T13)
- [ ] Daftar/detail lisensi menampilkan status, sequence, expiry, key_id dan binding.
- [ ] Suspend/revoke meminta alasan dan autentikasi ulang.
- [ ] Perubahan status tercatat di audit.
- [ ] Histori issuance tidak dapat diedit/dihapus.
- [ ] Dashboard menghitung data lokal dengan benar.
- [ ] Dashboard tidak menampilkan status sinkronisasi server fiktif.
- [ ] Empty state dan error state tampil benar.

### TC-14 — Backup, Restore, and Recovery (T14)
- [ ] Backup terenkripsi dapat diekspor melalui SAF.
- [ ] File backup dapat dipindahkan ke perangkat uji lain.
- [ ] Password/derived key tidak disimpan/log.
- [ ] Password salah ditolak.
- [ ] File rusak, terpotong, atau dimodifikasi ditolak.
- [ ] Schema/app version tidak kompatibel ditolak.
- [ ] Database aktif tidak berubah saat validasi/restore gagal.
- [ ] Restore valid berjalan dalam maintenance mode.
- [ ] Backup tidak mengandung private key Keystore.
- [ ] Perangkat baru membuat key baru.
- [ ] Root authorization valid diperlukan untuk aktivasi otoritas baru.
- [ ] Root authorization palsu/expired ditolak.
- [ ] Restore tidak membuat dua administrator aktif.
- [ ] Histori pembayaran, lisensi, audit, dan credit ledger tetap utuh.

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
- [ ] Buat tenant POS dan simpan.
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
- [ ] Pastikan request baru dari device revoked ditolak.

### E2E-06 — Recovery Perangkat Administrator
- [ ] Buat backup terenkripsi.
- [ ] Simulasikan kehilangan perangkat lama.
- [ ] Buat Administrator Signing Key baru di perangkat pengganti.
- [ ] Otorisasi dengan Root Key offline.
- [ ] Restore database dan histori.
- [ ] Pastikan private key lama tidak diasumsikan tersedia.
- [ ] Pastikan hanya otoritas baru yang diotorisasi aktif.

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
