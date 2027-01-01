# 04 — UI/UX DESIGN
# PLATFORM ADMINISTRATOR APP

**Status:** Baseline desain UI/UX — Fase 3  
**Platform:** Android phone/tablet, offline-first  
**Target pengguna:** Administrator platform tunggal

## 1. Prinsip Desain

- Admin tool, bukan aplikasi kasir: prioritaskan keterbacaan, kontrol, status, dan konfirmasi.
- Visual modern, rapi, profesional, tidak padat.
- Semua tindakan administratif penting harus jelas dampaknya.
- Jangan menyembunyikan status integrasi produk, masa aktif, pembayaran, atau perangkat.
- Layout adaptif untuk ponsel dan tablet; pada layar lebar gunakan navigation rail dan content pane.
- Bahasa UI Indonesia; format uang Rupiah; tanggal/waktu lokal untuk tampilan, UTC untuk penyimpanan.
- Tidak ada elemen dekoratif yang mengganggu data operasional.

## 2. Design System

### 2.1 Warna

Gunakan palet netral dengan aksen hijau-teal yang konsisten. Nilai berikut adalah token desain awal dan dapat disesuaikan hanya melalui satu theme source.

| Token | Hex | Pemakaian |
|---|---|---|
| Primary | #176B5B | Tombol utama, navigasi aktif |
| Primary Dark | #104B41 | Header/aksen gelap |
| Primary Container | #D9EEE8 | Highlight lembut |
| Secondary | #3E6470 | Informasi sekunder |
| Background | #F5F7F6 | Latar utama |
| Surface | #FFFFFF | Kartu dan dialog |
| Surface Variant | #E9EFED | Input, panel sekunder |
| Text Primary | #172522 | Teks utama |
| Text Secondary | #64736F | Metadata |
| Outline | #D5DEDA | Border/divider |
| Success | #247A4B | Aktif/berhasil |
| Warning | #A76512 | Perlu perhatian |
| Error | #B3261E | Gagal/revoked |
| Info | #28658A | Informasi sistem |

Kontras teks harus memenuhi keterbacaan. Status tidak boleh dibedakan dengan warna saja; selalu sertakan label dan ikon.

### 2.2 Tipografi

- Gunakan font sistem Android / Roboto.
- Display/halaman: 24sp, weight semibold.
- Section title: 18sp, weight semibold.
- Card title: 16sp, weight medium.
- Body: 14sp.
- Label/metadata: 12sp.
- Tombol: 14sp, weight semibold.
- Angka penting (saldo, nominal, masa berlaku): 20–28sp dengan tabular numerals bila tersedia.

### 2.3 Bentuk dan Spasi

- Grid dasar 4dp; jarak konten utama 16dp.
- Card radius 12dp; dialog/bottom sheet 16dp.
- Input tinggi minimum 52dp.
- Tombol utama tinggi minimum 48dp.
- Touch target minimum 48dp.
- Elevasi rendah; utamakan border dan pemisahan ruang.
- Jangan menampilkan tabel lebar yang memaksa scroll horizontal di ponsel; gunakan list row/card.

### 2.4 Komponen

- Primary button: satu aksi utama per layar.
- Secondary button: aksi alternatif.
- Destructive button: warna error + dialog konfirmasi.
- Status chip: label teks + ikon; status tidak hanya warna.
- Search field: pencarian lokal dengan clear action.
- Filter chips: status, produk, rentang tanggal bila relevan.
- Empty state: ikon sederhana, alasan, satu CTA yang relevan.
- Error state: pesan yang dapat ditindaklanjuti dan tombol coba lagi bila aman.
- Loading: skeleton/progress; jangan tampilkan data sukses sebelum transaksi commit.
- Confirmation dialog: ringkas, menyebut objek dan konsekuensi.

## 3. Navigasi Utama

Navigation rail (tablet `>= 840.dp`) / bottom navigation bar (ponsel `< 840.dp`) dengan urutan wajib 5 menu utama:
1. **Beranda** — Ringkasan data yang tersimpan di perangkat (halaman pertama saat aplikasi dibuka)
2. **Aktivasi** — Scan QR Request (mempertahankan seluruh alur pemindaian & verifikasi QR)
3. **Data Induk**:
   - Daftar Produk
   - Usaha Terdaftar
   - Daftar Perangkat
   - Kelola Paket
4. **Langganan**:
   - Kelola Langganan
   - Pembayaran & Alokasi (verifikasi administrator tetap terpisah dari aktivasi langganan)
5. **Lainnya** (dua kategori expandable/collapsible, maksimal satu terbuka sekaligus):
   - **Operasional Mitra**: Kredit Mitra Parfum (FEFO)
   - **Keamanan & Pemeliharaan**: Manajemen Lisensi, Riwayat Aktivitas (Baca-Saja), Cadangan & Pemulihan
   - Akses Pengaturan Keamanan & Kunci Aplikasi tersedia melalui ikon aksi di top bar (`Beranda` dan `Lainnya`).

Navigasi utama bersifat **permanen** di seluruh halaman utama, subkategori, daftar, detail, dan formulir:
- **Ponsel (`< 840.dp`)**: Bottom Navigation Bar selalu terlihat di bagian bawah dengan menghormati `safeDrawing` / navigation bar inset sistem agar konten tidak tertutup.
- **Tablet (`>= 840.dp`)**: Navigation Rail selalu terlihat di sisi kiri dengan area konten utama di sebelah kanan.
- **Penanda tab aktif**: indikator aktif selalu mengikuti **kategori induk** halaman yang sedang dibuka (mis. membuka `Daftar Produk` dari Beranda atau Data Induk tetap menyorot tab `Data Induk`; membuka `Pembayaran & Alokasi` tetap menyorot tab `Langganan`; membuka `Manajemen Lisensi`, `Riwayat Aktivitas`, `Kredit Mitra`, atau `Cadangan & Pemulihan` tetap menyorot tab `Lainnya`).
- **Pengecualian**: layar Kunci Aplikasi / Inisialisasi / Recovery (`SecurityGateHost`) tetap berada di luar shell navigasi utama.
- Tidak ada menu ganda, dan perpindahan tab tetap mempertahankan back stack, tombol Kembali Android, serta formulir yang belum disimpan.

## 4. Peta Layar dan Wireframe Teks

### 4.1 App Lock / Autentikasi

    [Logo Platform Administrator]
    Masukkan PIN administrator
    [ PIN •••• ]
    [Buka aplikasi]
    Biometrik (opsional)
    [Lupa PIN / Recovery] (alur aman, bukan reset tanpa otorisasi)

States:
- First run: wizard inisialisasi administrator dan pembuatan key.
- Locked: tampilkan sisa waktu lockout bila ada.
- Recovery required: hanya alur recovery resmi; jangan memberi bypass.

### 4.2 Beranda / Ringkasan (T13)

Urutan wajib konten Beranda:
1. **Header Beranda**: judul `Beranda`, tombol Muat Ulang, Keamanan, dan Kunci Aplikasi (masing-masing dengan deskripsi aksesibilitas dan target sentuh minimal 48dp).
2. **Informasi penyimpanan lokal**: menampilkan `"Data tersimpan di perangkat"` serta waktu pembaruan terakhir tanpa istilah teknis `"Offline-first (tanpa backend)"`.
3. **Ringkasan Registrasi**: tiga kartu sejajar — `Produk`, `Usaha Terdaftar`, `Perangkat` dengan angka utama tabular lebih menonjol daripada label dan rincian jumlah aktif/total.
4. **Perlu Perhatian**: hanya menampilkan empat jumlah tindakan administrator (tetap menampilkan `0` bila belum ada):
   - **Aktivasi menunggu diproses** (jumlah perangkat berstatus `PENDING`) → membuka `Daftar Perangkat` dengan filter `PENDING`.
   - **Pembayaran menunggu verifikasi** → membuka `Pembayaran & Alokasi` dengan filter `PENDING_VERIFICATION`.
   - **Langganan bermasalah** (`GRACE` + `EXPIRED` + `SUSPENDED`) → membuka `Kelola Langganan` (dengan filter status tunggal bila hanya satu status bermasalah yang > 0, atau tanpa filter agar tidak menyembunyikan item lain bila lebih dari satu status > 0).
   - **Lisensi ditangguhkan** → membuka `Manajemen Lisensi` dengan filter `SUSPENDED`.
5. **Aktivitas Terbaru**: maksimal 3 aktivitas aktual dengan waktu, pelaku, alasan aman, status ikon + teks, dan tombol `Lihat Semua` menuju Riwayat Aktivitas.
6. **Akses Cepat**: tombol langsung menuju **`Aktivasi`** dan **`Produk`**.

Rincian penuh status tidak lagi ditampilkan di Beranda, melainkan dipindahkan ke halaman modul terkait:
- **Status Lisensi** (`Diterbitkan`, `Aktif`, `Ditangguhkan`, `Dicabut`, `Digantikan`) → `Manajemen Lisensi`.
- **Status Langganan** (`Aktif`, `Masa Tenggang`, `Kedaluwarsa`, `Uji Coba`, `Menunggu`, `Ditangguhkan`, `Dibatalkan`) → `Kelola Langganan`.
- **Status Pembayaran** (`Tercatat`, `Menunggu Verifikasi`, `Terverifikasi`, `Ditolak`, `Dibatalkan`) → `Pembayaran & Alokasi`.
- **Status Kredit** (`Aktif`, `Habis`, `Kedaluwarsa`, `Dicabut`) → `Kredit Mitra`.

Pola layout adaptif Beranda:
- Ponsel (`< 700.dp`): satu kolom vertikal scrollable, padding dan jarak utama `16.dp`.
- Tablet / layar lebar (`>= 700.dp` pada panel konten di sebelah Navigation Rail): kartu `Perlu Perhatian` tersusun dua kolom berpasangan dengan tinggi kartu konsisten dan lebar konten maksimum `1120.dp`.

Standar pemetaan label status bahasa Indonesia pada lapisan presentasi (enum internal, skema database, dan kontrak API tidak berubah):

| Nilai Internal | Label UI |
|---|---|
| `ISSUED` | Diterbitkan |
| `ACTIVE` | Aktif |
| `SUSPENDED` | Ditangguhkan |
| `REVOKED` | Dicabut |
| `SUPERSEDED` | Digantikan |
| `GRACE` | Masa Tenggang |
| `EXPIRED` | Kedaluwarsa |
| `TRIAL` | Uji Coba |
| `PENDING` | Menunggu |
| `CANCELLED` | Dibatalkan |
| `EXHAUSTED` | Habis |
| `RECORDED` | Tercatat |
| `PENDING_VERIFICATION` | Menunggu Verifikasi |
| `VERIFIED` | Terverifikasi |
| `REJECTED` | Ditolak |
| `VOIDED` | Dibatalkan |
| `REACTIVATED` | Dipulihkan |

Beranda mendukung state: loading awal, refresh berlangsung (`LinearProgressIndicator` tanpa menyembunyikan data sebelumnya), data kosong, data tersedia, dan error/kegagalan database dengan tombol `Coba Lagi`. Beranda hanya menampilkan ringkasan dan tautan dari database lokal.

### 4.3 Product Registry

    Produk
    [Cari produk........................] [Status]
    [POS Parfum]       Aktif / Adapter siap
    [Laundry]          Terdaftar / QR belum aktif
    [ + Tambah Produk ]

Detail produk:
- product_id (read-only setelah histori terbentuk)
- Nama, applicationId, namespace
- Versi kontrak, adapter key
- Status integrasi dan status produk
- Daftar tenant dan paket terkait
- Tombol Edit Metadata / Aktifkan / Nonaktifkan

Adapter Laundry menampilkan peringatan "Integrasi QR belum tersedia" dan tidak memiliki tombol penerbitan.

### 4.4 Tenant Registry

    Tenant
    [Cari nama / ID....................]
    Filter: [Produk] [Model] [Status]
    [Nama tenant] [Produk] [Status]
    [Nama tenant] [Produk] [Status]
    [ + Tambah Tenant ]

Form tenant:
- Produk (wajib)
- Model pelanggan (Laundry: STANDARD_SUBSCRIPTION untuk pelanggan umum atau PERFUME_PARTNER_CREDIT untuk mitra parfum)
- Nama usaha, nama pemilik, kontak, email opsional, catatan
- tenant_id dibuat otomatis dan tidak dapat diedit

Detail tenant:
- Ringkasan status dan model pelanggan
- Perangkat
- Paket/langganan atau lot kredit (sesuai model)
- Pembayaran dan histori lisensi
- Audit terkait

Jangan menampilkan panel kredit untuk pelanggan umum Laundry. Jangan menampilkan subscription sebagai pengganti hak kredit mitra.

### 4.5 Device Registry

    Perangkat
    [Cari device / tenant / produk]
    Filter Produk: [Semua] [POS_PARFUM] ...
    Filter Status: [Semua] [Menunggu] [Aktif] [Ditangguhkan] [Ditolak] [Dicabut]
    Device ID / Label | Produk · Tenant | Status
    Detail:
      Product / Tenant / Device ID / ID Internal
      Fingerprint kunci publik (jika tersedia)
      Versi aplikasi & kontrak
      Otorisasi pertama / waktu dicabut
      Status kuota perangkat tenant (aktif / max_devices)
      Status dan histori binding (termasuk riwayat revoke sebelumnya)
      Aksi kontekstual sesuai status:
        - PENDING   : [Otorisasi] [Tangguhkan] [Tolak] [Transfer] [Cabut]
        - ACTIVE    : [Tangguhkan] [Transfer] [Cabut]
        - SUSPENDED : [Transfer] [Cabut]
        - REVOKED   : [Pulihkan Perangkat]
        - REJECTED  : [Hapus Perangkat]

Aturan tombol aksi, dialog konfirmasi, dan state UI:
- **Seluruh mutasi perangkat** (`Otorisasi`, `Tangguhkan`, `Tolak`, `Cabut`, `Transfer`, `Pulihkan Perangkat`, dan `Hapus Perangkat`) wajib meminta alasan untuk audit serta autentikasi ulang PIN administrator.
- **Pemulihan Perangkat `REVOKED` (`[Pulihkan Perangkat]`)**:
  - Tidak memerlukan pemindaian QR Request atau penerbitan QR Response baru.
  - Dialog konfirmasi pemulihan menampilkan ringkasan identitas lama yang tetap dipertahankan (`product_id`, `tenant_id`, `device_id`, dan fingerprint kunci bila ada), status kelayakan lisensi/langganan dan kuota `max_devices`, penegasan bahwa riwayat revoke sebelumnya tetap tersimpan, field alasan wajib, serta input PIN.
  - Jika hasil validasi kelayakan lisensi/identitas tidak memenuhi syarat (mis. langganan tidak aktif, kuota penuh, produk/tenant nonaktif, atau konflik binding), sistem menolak pemulihan dan menampilkan pesan error yang jelas dan dapat ditindaklanjuti di dialog/kartu aksi tanpa mengubah status `REVOKED`.
- **Penghapusan Perangkat `REJECTED` (`[Hapus Perangkat]`)**:
  - Tombol memakai gaya destruktif (`Error`) dan **hanya** tampil untuk perangkat berstatus `REJECTED`.
  - Wajib menampilkan dialog konfirmasi eksplisit yang menyebut `device_id`/label, tenant terkait, dan konsekuensi: perangkat ditolak dihapus dari daftar perangkat aktif sehingga perangkat dengan identitas instalasi yang sama boleh mengajukan pendaftaran baru lewat QR Request, sedangkan data tenant, transaksi pembayaran, lisensi, histori perangkat lain, serta histori audit tetap dipertahankan. Dialog juga meminta alasan dan PIN re-auth.
- **Loading, Error, dan Empty State**:
  - *Loading list / detail:* tampilkan indikator progress/skeleton; saat transaksi mutasi berlangsung (`isSubmitting`), seluruh tombol aksi dan tombol dialog konfirmasi/batal dinonaktifkan dengan `CircularProgressIndicator` untuk mencegah double submit.
  - *Error state:* kegagalan validasi lisensi/identitas, PIN salah/lockout, relasi lisensi terikat, atau kegagalan database menampilkan pesan error kontekstual tanpa stack trace dan membatalkan perubahan.
  - *Empty state:* tampilkan empty state daftar perangkat kosong (dengan catatan bahwa perangkat masuk dari QR Request), empty state filter/pencarian kosong beserta tombol `Reset Filter`, dan state belum ada perangkat terpilih pada layout tablet (atau kembali ke daftar dengan snackbar konfirmasi pada ponsel setelah perangkat `REJECTED` dihapus).

### 4.6 Plans & Subscriptions

Paket:
- Daftar paket per produk.
- Harga, durasi, grace, batas perangkat, entitlement.
- Edit paket tidak mengubah snapshot lisensi yang sudah terbit.
- Paket yang pernah digunakan tidak dihapus; nonaktifkan.

Subscription:
- Hanya untuk model subscription.
- Tampilkan status, paket, started_at, valid_until, grace_until.
- Aksi: aktivasi demo, aktivasi berbayar, perpanjangan, suspend/cancel.
- Tampilkan tanggal hasil perhitungan sebelum konfirmasi.

Untuk Laundry STANDARD_SUBSCRIPTION gunakan subscription SaaS. Untuk PERFUME_PARTNER_CREDIT jangan tampilkan kontrol subscription yang menyiratkan kredit order.

### 4.7 Payments

    Pembayaran
    Filter: [Menunggu] [Terverifikasi] [Ditolak]
    Tenant | Produk | Nominal | Tanggal | Status
    Detail pembayaran:
      Nominal, metode, referensi, bukti
      Target alokasi
      [Verifikasi] [Tolak]

Verifikasi/tolak wajib menampilkan ringkasan, meminta alasan bila ditolak, autentikasi ulang, dan mencatat audit. Bukti pembayaran dibuka dari penyimpanan privat; jangan menyalin ke log.

### 4.8 QR Issuer

    QR Issuer
    [Buka Kamera / Scan QR]
    atau [Pilih gambar QR] bila didukung aman
    ------------------------------------------------
    Hasil pemindaian:
    Produk | Versi kontrak
    Tenant | Device
    Challenge | Batas waktu
    Fingerprint kunci perangkat
    Kode pencocokan 8 digit (monospace)
    Status validasi
    ------------------------------------------------
    Keputusan:
    [Ikat Perangkat] (hanya setelah kode cocok manual)
    [Tolak Request]

Setelah binding dan otorisasi perangkat:
    [Terbitkan QR Response]
    - Jika CENTRAL_CATALOG aktif: satu response v2 dengan envelope terenkripsi.
    - Jika tidak entitled: response v1 biasa tanpa envelope/key.
    [QR Response]
    Berlaku untuk request ini
    [Selesai]

States:
- Invalid/expired/replay/binding mismatch/pairing mismatch: blokir binding dan penerbitan; tampilkan alasan yang jelas.
- Pairing code wajib dibandingkan dengan kode di POS sebelum tombol Ikat Perangkat aktif.
- Adapter nonaktif: tampilkan "Integrasi produk belum tersedia".
- Signing unavailable: jangan menampilkan QR sukses.
- Jangan menampilkan private key atau data sensitif payload.

### 4.9 License Management

- List license per tenant/device dengan status, sequence, masa berlaku.
- Detail menampilkan payload digest, key_id, kontrak, entitlement snapshot.
- Aksi suspend/revoke hanya sesuai kebijakan; konfirmasi dan audit.
- Histori issuance immutable pada UI.

### 4.10 Credit Mitra

Hanya ditampilkan untuk tenant dengan model PERFUME_PARTNER_CREDIT dan produk yang mengaktifkan fitur tersebut.

    Kredit Mitra
    Saldo tersedia
    Lot aktif: jumlah | sisa | kedaluwarsa
    [Tambah Lot Kredit]
    Ledger:
    Grant / Consume / Adjustment / Reversal / Expire

Tampilkan urutan FEFO dan tanggal kedaluwarsa per lot. Tidak ada pengurangan manual tanpa alasan dan audit. Jangan tampilkan modul ini sebagai subscription atau poin loyalitas.

### 4.11 Audit

- Search event, filter waktu, aksi, entitas, outcome.
- Detail actor, waktu, entity, reason, metadata aman, digest.
- Tidak ada tombol edit/delete.
- Empty state: "Belum ada aktivitas tercatat".

### 4.12 Backup & Recovery

Backup:
- Tampilkan waktu backup terakhir dan status.
- Tombol Buat Backup → konfirmasi → password backup → progress → hasil file.
- Ekspor memakai Android Storage Access Framework.
- Jangan menyimpan password backup.

Restore:
- Pilih file → validasi metadata/integritas → tampilkan ringkasan versi → autentikasi ulang → maintenance mode → restore.
- File invalid/incompatible tidak boleh menimpa database aktif.

Recovery & Cadangan Kunci:
- Di Pengaturan Keamanan (bagian Kunci Identitas Administrator), tampilkan status apakah kunci sudah memiliki cadangan dan apakah kunci bersifat recoverable atau legacy.
- Cadangkan Kunci: pilih lokasi simpan SAF → password cadangan + konfirmasi → reauth PIN → ekspor file `SBADM-KEY` terenkripsi. Jangan menampilkan private key atau menyimpan password.
- Pulihkan Kunci: pilih file `SBADM-KEY` → masukkan password → validasi header/dekripsi/pair-match/fingerprint/key_id → reauth PIN → konfirmasi eksplisit jika mengganti key aktif → simpan terenkripsi lokal + audit.
- Kunci legacy non-exportable tidak dapat dicadangkan ulang dan tidak dimigrasi diam-diam.
- Recovery otoritas baru tanpa cadangan kunci lama tetap mengikuti alur Root Key authorization tanpa bypass.

## 5. Loading, Empty, Error, dan Confirmation

| Kondisi | Tampilan |
|---|---|
| Loading list | Skeleton row atau progress kecil |
| Loading action | Tombol disabled + progress |
| Empty list | Penjelasan singkat + CTA tambah bila sesuai |
| Offline | Tidak perlu banner internet; tampilkan "Data tersimpan lokal" |
| Storage full | Error jelas; mutasi dibatalkan |
| DB failure | Error operasional; jangan tampilkan sukses |
| QR expired/replay | Status error dan tindakan scan ulang |
| Signing unavailable | Blokir penerbitan |
| Backup invalid | Alasan validasi; database aktif tidak disentuh |
| Permission denied | Jelaskan izin yang diperlukan dan cara membuka Settings |

Dialog konfirmasi untuk aksi irreversibel harus menyebut nama tenant/perangkat, konsekuensi, dan meminta alasan bila relevan.

## 6. Accessibility dan Responsiveness

- Target sentuh minimum 48dp.
- Kontras teks memadai.
- Status selalu berupa teks dan ikon, bukan warna saja.
- Support font scaling Android.
- Form memakai label permanen, bukan placeholder sebagai satu-satunya label.
- Error ditampilkan dekat field terkait.
- Tablet memakai dua panel/list-detail bila lebar memadai; ponsel memakai navigasi bertingkat.
- Tidak ada informasi penting yang hanya tersedia melalui gesture.

## 7. Kriteria Selesai Fase 3 — UI/UX

- Semua sembilan modul MVP memiliki layar atau lokasi navigasi yang jelas.
- Perbedaan subscription umum Laundry dan kredit mitra terlihat di UI.
- QR Laundry nonaktif sampai kontrak tersedia.
- Alur pembayaran, signing, revoke, backup, dan recovery memiliki konfirmasi aman.
- Loading, empty, error, dan offline state ditentukan.
- Layout ponsel/tablet dan aksesibilitas diperhitungkan.


## 4.4-A Pemulihan Tenant Ditutup

Pada halaman Detail Tenant, jika status `CLOSED`, tampilkan status **Ditutup** dan aksi khusus **Buka Kembali Tenant**.

Dialog konfirmasi:
- Jelaskan bahwa tenant akan berubah menjadi Aktif dan identitas tenant tidak berubah.
- Wajib isi alasan pembukaan kembali.
- Wajib autentikasi ulang PIN Admin.
- Tombol utama: **Buka Kembali**; tombol sekunder: **Batal**.

State:
- Saat proses berjalan, tombol dinonaktifkan dan tampilkan indikator proses.
- Jika berhasil, status detail dan daftar diperbarui menjadi **Aktif**, serta tampilkan konfirmasi singkat.
- Jika gagal, pertahankan status **Ditutup** dan tampilkan pesan aman yang menjelaskan blocker.
- QR Request yang menemukan tenant CLOSED menampilkan pesan bahwa tenant harus dibuka kembali dari Detail Tenant oleh Admin; jangan menawarkan auto-reopen.
- Status CLOSED pada daftar, detail, filter, dan laporan harus konsisten menggunakan label **Ditutup**, bukan teks Inggris.
