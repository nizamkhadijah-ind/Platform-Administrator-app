# 05 — API CONTRACT
# PLATFORM ADMINISTRATOR APP

**Status:** Baseline kontrak internal dan pertukaran QR — Fase 3  
**Model MVP:** Offline-first, tanpa backend wajib  
**Database lokal:** Room  
**Catatan:** Istilah API pada dokumen ini mencakup kontrak use case internal dan kontrak pertukaran QR; bukan berarti tersedia REST server.

## 1. Batas Kontrak

MVP tidak memiliki endpoint HTTP publik. Alur data berjalan melalui:
1. UI → ViewModel → UseCase → Repository → Room.
2. QR Request aplikasi produk → Product Adapter → Shared License Core.
3. Shared License Core → Signing Service → QR Response.
4. Backup file melalui Android Storage Access Framework.

Jangan membuat Retrofit/server/API URL hanya untuk memenuhi istilah "API". Backend dan sinkronisasi cloud berada di luar MVP.

## 2. Aturan Umum Data

- Semua ID internal UUID.
- product_id, tenant_id, device_id, request_id dan license_id mengikuti identitas kontrak masing-masing.
- Timestamp kontrak UTC epoch milliseconds atau representasi final yang disepakati pada QR contract. Jangan mencampur format dalam satu versi.
- Nominal uang integer Rupiah.
- JSON disimpan hanya untuk snapshot/metadata terkontrol; jangan menjadikan JSON sebagai pengganti kolom relasional inti.
- Input QR dan file backup dianggap tidak tepercaya.
- Semua operasi mutasi memiliki hasil eksplisit dan error code domain.
- Operasi sensitif memerlukan autentikasi ulang.
- Data sensitif tidak ditulis ke log.

## 3. Kontrak Use Case Internal

Bentuk di bawah adalah kontrak logis. Implementasi Kotlin dapat memakai sealed result/domain model; nama tipe harus konsisten dengan dokumen ini.

#### 3.0 Administrator Bootstrap, Lock, and Key Lifecycle

**GetAdministratorSetupState**
Response: setupRequired, pinConfigured, activeSigningKeyStatus, recoveryRequired.

**BootstrapAdministrator**
Request: pin (transient), pinConfirmation (transient), keyCreationRequest.
Response: setupCompleted, signingKeyId, publicKeyFingerprint.

Aturan:
- Setup hanya sekali pada database yang belum memiliki verifier PIN dan otoritas aktif.
- PIN dan konfirmasi harus cocok; simpan verifier salted, bukan PIN.
- Buat key melalui SigningService/Android Keystore; private key tidak pernah keluar dari provider.
- Bootstrap dan penetapan state/key metadata dilakukan atomik sejauh kemampuan platform; kegagalan harus meninggalkan setup aman dan dapat diulang.
- Setelah bootstrap, pembukaan aplikasi memerlukan PIN atau biometrik yang telah diikat ke autentikasi lokal.
- Ubah PIN memerlukan PIN lama atau autentikasi ulang yang sah.
- Lupa PIN tidak memiliki bypass lokal; hanya Root-authorized recovery yang boleh menginisialisasi ulang kredensial.

**ChangeAdministratorPin**
Request: currentPin, newPin, newPinConfirmation (semua transient).
Response: changed.

**RecoverAdministratorAuthority**
Request: newAdministratorPublicKey, rootAuthorization, validatedBackupToken, reauthenticationProof.
Response: newKeyId, recoveryCompleted, auditEventId.

Aturan key lifecycle:
- Generate, activate, retire, dan revoke key harus tercatat pada audit.
- Public key/fingerprint boleh diekspor; private key tidak boleh diekspor.
- Rotasi tidak menghapus metadata key lama yang masih diperlukan untuk verifikasi histori.
- Algoritma, canonicalization, sertifikat Root, dan format otorisasi tetap pending sampai kontrak resmi disetujui.

## 3.1 Product Registry

**CreateProduct**
Request:
- productId
- name
- applicationId? 
- androidNamespace?
- contractVersion
- adapterKey
- integrationStatus
- metadata

Response:
- productId
- status
- createdAt

Validasi:
- productId unik dan format stabil.
- adapter harus terdaftar.
- adapter Laundry tetap DISABLED_PENDING_CONTRACT.
- productId tidak dapat diganti setelah memiliki histori.

**UpdateProduct**
Request: productId, perubahan metadata yang diizinkan, alasan.
Response: product snapshot terbaru.
Error: NOT_FOUND, CONFLICT, PRODUCT_DISABLED, VALIDATION_ERROR.

### 3.2 Tenant Registry

**CreateOrResolveTenantFromProductRequest**
Request:
- productId
- tenantId — UUID stabil yang dibuat aplikasi produk (POS/Zamira), bukan dibuat Admin App.
- customerModel
- displayName
- ownerName?
- contactPhone?
- email?
- businessReference?
- notes?
- validatedRequestId — referensi QR Request yang sudah lolos parser, expiry, challenge, dan replay validation.

Response:
- centralBusinessId — UUID primary key record tenant di database Admin App.
- tenantId — nilai yang sama persis dengan tenantId dari aplikasi produk.
- productId
- customerModel
- status
- createdAt

Validasi dan aturan:
- Hanya dapat dipanggil dari alur QR Request produk yang tervalidasi; UI tidak boleh mengetik, membuat, atau mengganti tenantId secara bebas.
- tenantId harus UUID valid dan diperlakukan sebagai identitas tenant milik aplikasi produk.
- Admin App membuat centralBusinessId internal sendiri; centralBusinessId tidak menggantikan tenantId produk.
- Jika pasangan productId + tenantId sudah ada, lakukan resolve secara idempotent; jangan membuat record duplikat.
- Jika tenantId sudah terdaftar dengan productId atau customerModel yang berbeda, tolak sebagai CONFLICT dan catat audit.
- Product harus terdaftar, aktif, dan adapter integrasinya siap untuk jenis operasi yang diminta.
- customerModel harus valid untuk produk. Laundry: STANDARD_SUBSCRIPTION atau PERFUME_PARTNER_CREDIT.
- Model pelanggan tidak boleh diubah diam-diam setelah ada subscription/credit/issuance. Perubahan memerlukan proses migrasi eksplisit.
- Admin App tidak boleh mengarang tenantId baru ketika menerima QR Request.

### 3.3 Device Registry

**RegisterOrResolveDevice**
Request: productId, tenantId, deviceId, appVersion?, contractVersion?, deviceLabel?
Response: deviceRef, status, bindingStatus.

Validasi:
- product/tenant cocok.
- device identity bukan IMEI/serial.
- revoked/suspended tidak dapat diotorisasi otomatis.

**ChangeDeviceStatus**
Request: deviceRef, action (SUSPEND/REVOKE/REACTIVATE bila kebijakan mengizinkan), reason, reauthenticationProof.
Response: status, occurredAt, auditEventId.

**TransferDeviceAuthorization**
Request: sourceDeviceRef, targetDeviceId, targetDeviceLabel?, appVersion?, contractVersion?, reason, reauthenticationProof.
Response: sourceDeviceStatus=REVOKED, targetDeviceRef, targetDeviceStatus, bindingHistoryIds, auditEventId.

Validasi transfer:
- Source harus ACTIVE dan terikat pada tenant/product yang dimaksud.
- Target device identity harus valid; target yang sudah terikat tenant lain tidak boleh ditimpa.
- Periksa max_devices dan entitlement sebelum mutasi.
- Transfer satu transaksi: cabut binding/otorisasi lama, buat atau resolve binding target, tulis histori source dan target, serta audit.
- Jika salah satu langkah gagal, seluruh transaksi rollback; jangan ada dua perangkat aktif karena transfer parsial.
- Transfer tidak menghapus license/issuance historis; penerbitan lisensi baru tetap mengikuti alur QR dan sequence.

Error: NOT_FOUND, BINDING_MISMATCH, DEVICE_LIMIT_REACHED, RECOVERY_NOT_AUTHORIZED, CONFLICT, VALIDATION_ERROR.

### 3.4 Plans & Subscriptions

**CreatePlan**
Request: productId, planId, name, priceAmount, currency, durationDays?, planType, graceDays, maxDevices?, entitlements.
Response: plan snapshot.

**ActivateOrExtendSubscription**
Request: tenantId, planId, activationType (PAID/TRIAL/ADMIN_ADJUSTMENT), verifiedPaymentId?; reason untuk adjustment.
Response: subscriptionId, status, startedAt, validUntil, graceUntil, entitlementSnapshot.

Validasi:
- Hanya tenant model subscription.
- Laundry STANDARD_SUBSCRIPTION dapat memakai use case ini.
- Laundry PERFUME_PARTNER_CREDIT ditolak untuk aktivasi subscription SaaS.
- Pembayaran harus VERIFIED untuk aktivasi berbayar.
- Demo mengikuti kebijakan produk; tidak hardcode 14 hari.
- Perpanjangan idempotent dan menghitung dari valid_until bila masih aktif, jika tidak dari waktu aktivasi baru.
- Hasil perhitungan ditampilkan sebelum commit.

### 3.5 Manual Payments

**RecordPayment**
Request: productId, tenantId, amount, currency, method, referenceNumber?, proofUri?, paidAt?
Response: paymentId, status=PENDING_VERIFICATION.

**VerifyPayment**
Request: paymentId, decision (VERIFY/REJECT), note?, reauthenticationProof.
Response: paymentId, status, verifiedAt?, auditEventId.

Validasi:
- amount > 0.
- Payment belum diverifikasi/ditolak final.
- Verifikasi tidak otomatis menerbitkan lisensi; alur alokasi dan aktivasi dilakukan eksplisit.
- Payment dan license issuance adalah transaksi domain terpisah.
- Tidak ada payment gateway MVP.

### 3.6 QR Issuer

**ParseAndValidateQrRequest**
Input: raw QR string.
Output:
- productId
- contractVersion
- requestId
- tenantId
- deviceId
- challenge metadata
- request summary
- validation status
- validation error code?

Validasi:
- batas panjang payload dan encoding.
- format/version dikenal.
- product_id terdaftar dan adapter aktif.
- challenge dan request belum expired/replay.
- tenant/device binding cocok.
- request tidak dipercaya hanya karena field identitasnya valid.
- QR Laundry ditolak selama adapter nonaktif.

**IssueQrResponse**
Request:
- validatedRequestId
- administratorDecision
- reauthenticationProof
- optional payment/subscription action reference

Response:
- responsePayload (opaque, mengikuti adapter contract)
- responseDigest
- licenseId
- licenseSequence
- issuedAt

Operasi atomik:
1. Recheck state request dan entitlement dalam transaksi.
2. Pastikan pembayaran/aktivasi sah.
3. Tentukan license sequence berikutnya.
4. Bentuk canonical payload adapter.
5. Sign melalui SigningService.
6. Simpan license_records, issuance_requests, sequence/idempotency, dan audit.
7. Commit.
8. Baru tampilkan QR.

Jika signing atau commit gagal, jangan menghasilkan response sukses.

### 3.7 License Management

**SuspendOrRevokeLicense**
Request: licenseId, action, reason, reauthenticationProof.
Response: licenseId, newStatus, auditEventId.

**GetLicenseHistory**
Request: tenantId, optional deviceRef, pagination.
Response: daftar issuance berurutan berdasarkan issuedAt/sequence.

Aturan lifecycle: sequence monotonik untuk binding sesuai kontrak; perubahan status tidak menghapus issuance historis. Perubahan plan/entitlement membuat snapshot baru untuk issuance berikutnya dan tidak mengubah snapshot lisensi lama. Status lisensi dikelola eksplisit melalui ISSUED/ACTIVE/SUSPENDED/REVOKED/SUPERSEDED; setiap suspend/revoke memerlukan alasan, autentikasi ulang, dan audit. Subscription mengikuti transisi PENDING/TRIAL/ACTIVE/GRACE/EXPIRED/SUSPENDED/CANCELLED sesuai waktu dan kebijakan produk; evaluasi expiry/grace idempotent dan dapat dijalankan lokal saat aplikasi dibuka. Revocation pada perangkat offline tidak dijanjikan instan.

### 3.8 Credit Management — Mitra Parfum

**GrantCreditLot**
Request: tenantId, quantity, receivedAt, sourcePaymentId?, reason.
Response: lotId, grantedQuantity, expiresAt, ledgerEntryId.

Validasi:
- tenant.customerModel harus PERFUME_PARTNER_CREDIT.
- Hanya produk yang mengaktifkan model kredit.
- Untuk Laundry mitra parfum, expiry 12 bulan kalender sejak receivedAt.
- Pembayaran terkait harus verified jika lot dibeli; grant manual harus punya reason dan audit.

**ReconcileCreditConsumption**
Request: tenantId, signedEvidence, evidenceContractVersion.
Response: acceptedEntries, rejectedEntries, updatedLotBalances.

Validasi:
- Hanya bukti konsumsi yang autentik dan sesuai kontrak Laundry yang dapat diposting sebagai VERIFIED.
- QR Request biasa bukan bukti konsumsi.
- FEFO ditentukan dari lot expiry terdekat, lalu receivedAt.
- Idempotency wajib berdasarkan event identity dari bukti.
- Jangan mengonsumsi kredit untuk STANDARD_SUBSCRIPTION.
- Karena QR Laundry belum tersedia, use case ini tidak boleh diaktifkan di UI/adapter produksi sampai kontrak bukti tersedia.

### 3.9 Audit

**QueryAuditEvents**
Request: filter entityType?, entityId?, action?, outcome?, from?, to?, queryText? (hanya field aman: action/entityType/entityId/reason), page, pageSize.
Response: daftar event read-only dengan eventId, actorType/actorId, action, entityType/entityId, outcome, reason, occurredAt, dan metadata aman yang disanitasi. Detail event dapat menampilkan ringkasan perubahan before/after bila metadata memuatnya; jangan menampilkan secret.

Filter mendukung entity, action, outcome, rentang waktu, dan pencarian teks lokal pada field aman. Pagination stabil berdasarkan occurredAt lalu id/eventId. Tidak ada use case edit/delete audit melalui UI.

Semua mutasi administratif penting harus menghasilkan event yang dapat ditelusuri: product/tenant create-update-status, device authorize-suspend-revoke-transfer, plan/entitlement create-update-deactivate, subscription activate-renew-plan-change-expire-grace-suspend-cancel, payment verify-reject-allocation, credit grant-adjust-reversal, license issue-suspend-revoke, key lifecycle, bootstrap, PIN/recovery, backup/restore. Untuk perubahan status/konfigurasi, metadata aman menyimpan nilai before/after atau snapshot ringkas yang diperlukan untuk audit.

### 3.10 Backup & Recovery

**CreateBackup**
Request: destinationUri, password (transient in-memory only), reauthenticationProof.
Response: backupId, schemaVersion, fileSize, integrityDigest, status.

**ValidateBackup**
Request: sourceUri, password (transient).
Response: valid, schemaVersion, appVersion, createdAt, integrityStatus, compatibilityStatus.

**RestoreBackup**
Request: validatedBackupToken, reauthenticationProof.
Response: restoredSchemaVersion, restoredAt, auditEventId.

Aturan:
- Password tidak disimpan/log.
- Validasi dilakukan sebelum database aktif disentuh.
- Restore masuk maintenance mode dan mencegah mutasi paralel.
- Backup tidak berisi private key Keystore.
- Recovery perangkat baru memerlukan Root authorization terhadap Administrator Signing Key baru.

## 4. Kontrak QR Lintas Produk

### 4.1 Envelope Konseptual

QR Request dan QR Response harus memiliki envelope versioned yang mengidentifikasi:
- message type
- protocol/contract version
- product identifier
- payload encoding
- payload

Ini hanya struktur konseptual. Prefix, delimiter, JSON/CBOR, Base64URL, ukuran maksimum, canonical serialization, dan signature algorithm belum dikunci. Jangan implementasikan contoh format konseptual sebagai kontrak final.

### 4.2 POS Parfum

Baseline POS:
- Aplikasi POS membuat tenant UUID lokal yang stabil saat registrasi usaha; nilai ini menjadi tenant_id pada seluruh QR Request berikutnya.
- Admin App menerima tenant_id tersebut sebagai identitas tenant dari aplikasi produk; Admin App tidak membuat tenant_id pengganti.
- Admin App menyimpan UUID record pusatnya sendiri sebagai centralBusinessId (primary key internal tenants.id), terpisah dari tenant_id produk.
- QR Response harus mengikat dan mengembalikan tenant_id produk yang sama persis; centralBusinessId hanya untuk pemetaan administrasi dan tidak menggantikan tenant_id pada kontrak QR.
- Request berisi challenge acak, request_id, product_id, tenant_id, device_id, jenis request, versi aplikasi/kontrak, metadata lisensi yang diperlukan.
- Challenge maksimal 10 menit.

**Bukti implementasi POS yang telah diaudit (bukan asumsi format):**
- Request wire saat ini: `POSQR-REQ|v1|<base64url-payload-tanpa-padding>`.
- Payload UTF-8 memakai ordered length-prefixed fields dengan pola `<keyByteLength>:<key>=<valueByteLength>:<value>\n`; panjang dihitung dalam byte UTF-8, bukan jumlah karakter.
- Urutan field aktual: `schema_version`, `request_id`, `challenge_id`, `issued_at`, `expires_at`, `product_id`, `tenant_id`, `device_id`, `device_fingerprint`, `request_type`, `current_sequence`.
- `request_id` adalah UUID; challenge berasal dari 32 byte `SecureRandom`, Base64URL tanpa padding; TTL maksimum 600.000 ms.
- Product ID POS aktual: `pos-parfum-refill`.
- Request POS aktual TIDAK memiliki signature. Request adalah input tidak tepercaya; Admin wajib memvalidasi ukuran, versi, waktu, challenge, product/tenant/device binding, serta replay/idempotency. Signature ECDSA P-256/SHA-256 diterapkan pada QR Response, bukan request.
- Source POS saat ini menggunakan length-prefixed UTF-8, bukan JSON/JCS, untuk serialisasi request dan response. Adapter POS wajib mengikuti implementasi aktual ini, bukan menebak format dari dokumen konseptual.
- UI POS yang diaudit saat ini menampilkan dan menyalin teks payload; belum menghasilkan gambar QR di layar. Ini adalah gap UI, bukan perubahan wire payload.
- Audit source POS belum menemukan test khusus untuk round-trip `encodeRequestToWire`; Admin parser tetap wajib memiliki test byte-level dan malformed-input sendiri.
- Format POS tersebut tidak otomatis menjadi prefix/kontrak Laundry. Prefix dan envelope lintas produk untuk Zamira harus ditetapkan eksplisit sebelum adapter Laundry diaktifkan.

- Response mengikat challenge, product_id, tenant_id, device_id, license_id, license_sequence, plan, entitlement, key_id, signature.
- **Kontrak QR Response POS aktual (`QrPayloadSerializer` pada `Pos-parfum-refil`):**
  - Wire format: `POSQR-RES|v1|<base64url-payload-tanpa-padding>|<base64url-signature-tanpa-padding>`.
  - Canonical payload (`canonicalResponseBytes`): length-prefixed UTF-8 ordered `<keyByteLength>:<key>=<valueByteLength>:<value>\n` (BUKAN JSON/JCS).
  - 16 field wajib dengan urutan tepat: `schema_version` (`v1`), `response_id` (UUID), `request_id` (UUID), `challenge_id` (32-byte Base64URL tanpa padding), `product_id` (`pos-parfum-refill` di wire, dipetakan kanonis ke `POS_PARFUM` di DB Admin), `tenant_id` (UUID POS persis, tidak pernah diganti `centralBusinessId`/`tenants.id`), `device_id`, `license_id`, `plan_code`, `subscription_status`, `entitlements` (trim, buang blank, urut alfabetis, gabung `","`), `issued_at`, `valid_from`, `valid_until`, `sequence_number` (integer positif monotonik `> current_sequence`), `key_id`.
  - 3 field katalog opsional (disertakan di akhir secara berurutan hanya jika non-empty): `catalog_version`, `catalog_asset_sha256`, `catalog_key_b64`.
  - Signature: ECDSA P-256 / `SHA256withECDSA` format DER atas `canonicalResponseBytes`; public key X.509 SPKI.
- POS memvalidasi signature, request aktif, binding, expiry, replay, dan sequence rollback.
- Response idempotent; scan ulang tidak menggandakan masa aktif atau sequence baru.

Batas implementasi: codec `POSQR-RES|v1|` (`PosQrResponseCodec`), verifikator ECDSA P-256 (`PosQrSignatureVerifier`), signing `SHA256withECDSA` via Android Keystore (`SigningService.signPosCanonicalResponse`), use case registrasi tenant & binding perangkat atomik dari QR POS tervalidasi (`BindPosTenantAndDeviceFromQrUseCase` pada M7-04C yang menghubungkan `CreateOrResolveTenantFromProductRequest` dan `RegisterOrResolveDevice` sambil mempertahankan `tenant_id` POS persis dan tidak memasukkan `centralBusinessId` ke `POSQR-RES|v1|`), use case issuance atomik (`IssuePosQrResponseUseCase` pada M7-04B), serta tampilan QR bitmap + copy wire telah diimplementasikan. **Blocker produksi terbuka:** adapter `POS_PARFUM` masih `DISABLED_PENDING_CONTRACT` secara default dan distribusi/verifikasi X.509 SPKI trusted public key ke aplikasi POS (`PosTrustedKeyProvisioningGate`) tetap fail-closed (`SIGNING_UNAVAILABLE`) sampai provisioning key lintas aplikasi diselesaikan; Root authorization / key rotation formal tetap wajib diselesaikan sebelum rilis produksi. Kontrak QR Request Laundry tetap pada Bagian 4.3 (`DISABLED_PENDING_CONTRACT`).

### 4.3 Laundry Management

**Kontrak QR Request Laundry yang disepakati:**
- Envelope: `SBQR-REQ|v1|<base64url-payload-tanpa-padding>`; ini khusus adapter Laundry dan tidak mengubah envelope POS `POSQR-REQ|v1|` yang tetap didukung.
- Payload: ordered length-prefixed UTF-8 dengan pola `<keyByteLength>:<key>=<valueByteLength>:<value>\n`; panjang key/value dihitung dalam byte UTF-8.
- Urutan field wajib: `schema_version`, `request_id`, `challenge_id`, `issued_at`, `expires_at`, `product_id`, `tenant_id`, `device_id`, `device_fingerprint`, `request_type`, `current_sequence`.
- `request_id` UUID; `challenge_id` berasal dari 32 byte `SecureRandom`, Base64URL tanpa padding; TTL maksimal 600.000 ms.
- QR Request tidak ditandatangani. Parser harus memperlakukan seluruh input sebagai untrusted dan memvalidasi batas ukuran, Base64URL ketat, UTF-8 valid, field/urutan/duplikasi, schema version, timestamp/expiry, challenge, product/tenant/device binding, replay, dan idempotency.
- Zamira wajib menghasilkan QR bitmap dari wire string. Admin App wajib dapat memindai dan mem-parse envelope ini; adapter Laundry tetap nonaktif sampai implementasi dan test lintas aplikasi lulus.
- QR Response Laundry wajib mengikat request/challenge, product, tenant, device, dan centralBusinessId sebagai signed claim; signature ECDSA P-256/SHA-256 diverifikasi sebelum Zamira menyimpan central_business_id atau mengubah registration status. Jangan menganggap canonicalization response selesai hanya dari kesamaan algoritme; byte canonical payload harus dikunci pada implementasi adapter kedua aplikasi.
- Test wajib mencakup golden byte vectors, round-trip, malformed/oversized, invalid Base64URL/UTF-8, expired/future timestamp, duplicate fields, replay, tampered payload, binding mismatch, serta response signature/binding.


- Product ID: LAUNDRY_MANAGEMENT.
- Pola identitas tenant mengikuti POS: Zamira membuat tenant UUID lokal yang stabil; Admin App menerima dan memvalidasi tenant_id tersebut, lalu membuat centralBusinessId internal terpisah.
- Nilai centralBusinessId dipetakan kembali ke field central_business_id di Zamira; businesses.id/tenant_id lokal tidak ditimpa.
- Saat kontrak QR Response difinalkan, QR Response wajib membawa central_business_id sebagai claim yang ikut ditandatangani, sekaligus mengembalikan tenant_id produk tanpa perubahan. Zamira hanya menyimpan central_business_id setelah signature dan seluruh binding tervalidasi.
- Implementasi QR Request/Response Laundry belum tersedia; adapter tetap DISABLED_PENDING_CONTRACT sampai parser/generator, kontrak byte-level response, dan test lintas aplikasi diverifikasi.
- Adapter Laundry berstatus DISABLED_PENDING_CONTRACT.
- Tidak boleh menerbitkan QR, lisensi, atau merekonsiliasi konsumsi kredit melalui kontrak tebakan.
- Integrasi dilakukan setelah Admin App selesai dibangun dan kontrak/aplikasi Laundry tersedia serta diverifikasi.
- Model bisnis yang harus didukung saat kontrak siap:
  - STANDARD_SUBSCRIPTION: langganan SaaS, tanpa kredit per order.
  - PERFUME_PARTNER_CREDIT: konsumsi satu kredit per order tersimpan, kredit lot berlaku 12 bulan dan FEFO.
- License, subscription, credit, dan loyalty points tetap terpisah.

## 5. Signing Contract

SigningService menyediakan operasi logis:
- getActiveKeyMetadata()
- sign(canonicalPayload)
- verifyRootAuthorization(authorizationEnvelope)
- activateNewAdministratorKey(authorizationEnvelope)

Ketentuan:
- Interface tidak mengekspos private key bytes.
- Private key administrator berada di Android Keystore.
- Root private key tetap offline.
- Jika signing gagal atau trusted public key POS belum ter-provision (`PosTrustedKeyProvisioningGate`), error `SIGNING_UNAVAILABLE` (fail-closed).
- Untuk kompatibilitas dengan implementasi POS yang telah diaudit: `signPosCanonicalResponse` menandatangani `canonicalResponseBytes` (length-prefixed UTF-8) memakai Android Keystore ECDSA P-256 / `SHA256withECDSA` format DER, kompatibel dengan `EcdsaQrSignatureVerifier` (`X.509 SPKI`) di POS. `SigningService.sign(...)` umum tetap fail-closed untuk produk/kontrak lain yang belum disetujui.
- Key lifecycle, Root authorization, distribusi trusted SPKI key lintas aplikasi, dan rotation protocol tetap harus diselesaikan sebelum produksi. Algoritme/canonicalization untuk produk selain POS tidak boleh diasumsikan sama sebelum kontraknya disepakati.
- Jangan membuat fallback unsigned response.

## 6. Error Contract

| Kode | Makna | Perilaku UI |
|---|---|---|
| VALIDATION_ERROR | Input/payload tidak valid | Tandai field atau minta scan ulang |
| NOT_FOUND | Data tidak ditemukan | Kembali ke pencarian |
| CONFLICT | Duplikasi/perubahan konflik | Muat ulang data |
| PRODUCT_DISABLED | Produk nonaktif | Blokir operasi |
| ADAPTER_UNAVAILABLE | Adapter belum siap | Tampilkan status integrasi |
| REQUEST_EXPIRED | Challenge/request kedaluwarsa | Minta QR baru |
| REPLAY_DETECTED | Request/challenge pernah dipakai | Blokir dan catat audit |
| BINDING_MISMATCH | Produk/tenant/device tidak cocok | Blokir dan tampilkan ringkasan aman |
| SUBSCRIPTION_INACTIVE | Hak subscription tidak aktif | Arahkan ke pemeriksaan paket |
| PAYMENT_NOT_VERIFIED | Pembayaran belum diverifikasi | Blokir aktivasi berbayar |
| DEVICE_NOT_AUTHORIZED | Device belum/ tidak berhak | Blokir penerbitan |
| CREDIT_INSUFFICIENT | Kredit mitra tidak cukup | Blokir order/license action sesuai kontrak |
| SIGNING_UNAVAILABLE | Key/signing tidak tersedia | Jangan tampilkan QR sukses |
| BACKUP_INVALID | File/password/integritas gagal | Database aktif tidak disentuh |
| BACKUP_INCOMPATIBLE | Versi backup tidak didukung | Tolak restore |
| RECOVERY_NOT_AUTHORIZED | Root authorization tidak sah | Batalkan recovery |
| STORAGE_FAILURE | Database/file storage gagal | Batalkan mutasi, jangan klaim sukses |

Error internal boleh memiliki detail diagnostik terpisah, tetapi tidak boleh membocorkan secret atau stack trace ke UI.

## 7. Idempotency dan Konsistensi

- Semua command yang berpotensi diulang memiliki operation/request ID.
- Pembayaran tidak boleh diverifikasi dua kali dengan hasil ganda.
- Aktivasi/perpanjangan subscription tidak boleh menggandakan durasi saat retry.
- QR Request yang sama tidak menerbitkan license sequence baru pada retry.
- Credit evidence yang sama hanya diposting sekali.
- Backup restore tidak boleh berjalan paralel dengan mutasi.
- Mutasi bisnis, ledger terkait, dan audit penting commit dalam satu transaksi.
- UI hanya menampilkan sukses setelah commit selesai.

## 8. Kontrak Waktu dan Expiry

- Simpan timestamp sebagai UTC.
- Challenge POS mengikuti baseline maksimal 10 menit.
- Credit lot Laundry mitra berlaku 12 bulan kalender sejak received_at.
- Subscription duration, trial, grace, dan offline expiry ditentukan per produk/paket.
- Jangan menerapkan demo 14 hari atau grace 30 hari POS ke Laundry secara otomatis.
- Perubahan jam perangkat dan last-known trusted time mengikuti kebijakan lisensi per produk; belum ada klaim perlindungan sempurna saat perangkat sepenuhnya offline.

## 9. Kontrak Storage dan File

- Bukti pembayaran disimpan sebagai URI privat/SAF dengan permission yang dikelola aplikasi; jangan mengasumsikan path filesystem permanen.
- Backup diekspor melalui SAF.
- Semua file impor divalidasi ukuran, format, versi, dan integritas sebelum diproses.
- File gagal validasi tidak boleh mengubah database.
- Nama file tidak boleh menjadi sumber kebenaran; metadata envelope yang diverifikasi adalah acuan.

## 10. Kriteria Selesai Fase 3 — API Contract

- Batas tidak adanya REST/backend MVP dinyatakan.
- Semua modul memiliki use case dan bentuk request/response logis.
- QR POS mengikuti baseline dan ketidakpastian kontrak final tetap terlihat.
- QR Laundry tetap dinonaktifkan sampai kontrak diverifikasi.
- Model pelanggan umum Laundry dan mitra parfum tidak tercampur.
- Error, idempotency, transaksi, waktu, signing, dan backup memiliki aturan.


## 11. Pemetaan Use Case ke Tabel Database

Nama tabel dan kolom pada `03-DATABASE-SCHEMA.md` adalah nama fisik kanonis (snake_case). Nama field request/response pada kontrak use case menggunakan camelCase; pemetaan dilakukan secara langsung tanpa mengganti arti atau tipe data. ID internal `id` tetap berbeda dari ID bisnis.

| Use case / domain | Tabel kanonis |
|---|---|
| Product Registry | `products` |
| Tenant Registry | `tenants` |
| Device Registry | `devices`, `device_binding_history` |
| Plans & Entitlements | `plans`, `plan_entitlements` |
| Subscription lifecycle | `subscriptions` |
| Manual payment & allocation | `payments`, `payment_allocations` |
| QR request, idempotency, issuance | `issuance_requests`, `license_records` |
| Signing key metadata | `signing_keys`, `admin_security_state` |
| Credit partner | `credit_lots`, `credit_ledger` |
| Audit | `audit_events` |
| Backup & recovery | `backup_records`, `admin_security_state` |

Pemetaan field penting:
- `productId` → `products.product_id`, `tenants.product_id`, `devices.product_id`, dan kolom `product_id` terkait.
- `tenantId` → `tenants.tenant_id` dan kolom `tenant_id` terkait.
- `centralBusinessId` → `tenants.id` (primary key internal Admin App); jangan mengirimkannya sebagai pengganti `tenantId` pada QR Request/Response.
- `deviceId` → `devices.device_id`; referensi relasional ke `devices.id` memakai `device_id_ref`.
- `planId` → `plans.plan_id`; relasi internal ke `plans.id` memakai `plan_id_ref`.
- `subscriptionId` → `subscriptions.subscription_id`; relasi internal ke `subscriptions.id` memakai `subscription_id_ref`.
- `paymentId` → `payments.payment_id`; relasi internal ke `payments.id` memakai `payment_id_ref`.
- `licenseId` → `license_records.license_id`.
- `requestId` → `issuance_requests.request_id`.
- `keyId` → `signing_keys.key_id` dan `license_records.key_id`.
- `receivedAt` / `expiresAt` → `credit_lots.received_at` / `credit_lots.expires_at`.
- `eventId` → `audit_events.event_id`.

Field kontrak yang merupakan nilai hasil/perintah sementara (misalnya `responseDigest`, `validatedBackupToken`, `reauthenticationProof`) tidak otomatis menjadi kolom. Simpan hanya snapshot/metadata yang memang didefinisikan schema. Setiap perubahan pemetaan wajib memperbarui schema dan kontrak dalam commit dokumentasi yang sama.


## 3.10A. Kontrak Backup dan Recovery T14 — Keputusan Final

### CreateBackup
Input logis: `destinationUri`, password sementara, `reauthenticationProof`.
1. Validasi reauth dan destination SAF.
2. Masuk snapshot barrier: blokir mutasi baru dan tunggu transaksi aktif selesai.
3. Ambil snapshot SQLite konsisten termasuk transaksi WAL yang committed.
4. Buat envelope berversi, derive key Argon2id, enkripsi AES-256-GCM dengan seluruh header sebagai AAD.
5. Ekspor melalui SAF; verifikasi ukuran dan hasil tulis.
6. Catat `backup_records` dan audit hanya setelah ekspor berhasil.
7. Bersihkan password, derived key, plaintext snapshot, dan file sementara secepat mungkin; jangan simpan/log secret.

Parameter tetap: Argon2id memory 19 MiB, iterations 2, parallelism 1, output 32 byte; salt 16 byte; AES-256-GCM nonce 12 byte dan tag 16 byte. Header maksimum 4 KiB; file maksimum 512 MiB. Parameter tak dikenal/tidak cocok ditolak.

### ValidateBackup
Input: `sourceUri`, password sementara.
Output: `valid`, metadata terverifikasi, status integrity, compatibility, dan token validasi sementara yang terikat pada file yang diperiksa.
- Validasi ukuran sebelum membaca penuh (maksimum 512 MiB); parse strict envelope dengan magic `SBADM-BKP`; validasi version/algoritma/parameter/panjang dan header maksimum 4 KiB.
- Verifikasi GCM tag dan AAD sebelum mempercayai metadata.
- Dekripsi hanya ke lokasi sementara privat.
- Validasi schema/app compatibility, SQLite `integrity_check`, dan `foreign_key_check`.
- Token validasi tidak boleh menjadi pengganti pemeriksaan ulang identitas file; ikat ke digest file dan sesi proses.
- Tidak ada perubahan pada database aktif selama validasi.

### RestoreBackup
Input: `validatedBackupToken`, `reauthenticationProof`.
- Pastikan file/digest sama dengan hasil validasi dan token belum kedaluwarsa/dipakai.
- Masuk maintenance mode, hentikan mutasi, tutup semua handle database.
- Buat rollback copy database aktif; swap hasil validasi secara atomik; reopen dan verifikasi.
- Bila swap/reopen/verifikasi gagal, rollback database aktif dan catat kegagalan. Jangan keluar maintenance mode dengan database yang tidak terverifikasi.
- Audit hasil hanya setelah keadaan database final diketahui.
- Private key Android Keystore tidak ada di backup dan tidak dianggap pulih.

### Administrator Recovery
- Pada perangkat baru, buat keypair administrator baru di Android Keystore.
- Sebelum aktivasi, pemilik wajib menyatakan perangkat lama tidak digunakan lagi dan menonaktifkannya secara operasional.
- Root authorization harus valid, tidak kedaluwarsa, mengikat device identity dan public-key fingerprint perangkat baru, memiliki authorization ID unik, dan menolak replay.
- Root public key tepercaya harus sudah tersedia. Bila belum, recovery lintas perangkat berstatus `RECOVERY_NOT_AUTHORIZED` dan tidak boleh diaktifkan.
- Keterbatasan offline wajib dijelaskan: aplikasi tidak dapat mencabut perangkat lama yang sedang terputus. Prosedur operasional pemilik bukan bukti pencabutan kriptografis.
- Root authorization wire format/certificate belum didefinisikan dalam kontrak ini; implementasi produksi terkait tetap [TERHALANG] sampai format resmi disepakati.

## Addendum P2 — Provisioning Kunci Katalog POS Terikat Perangkat (2026-12-29)

### Status
Kontrak ini berlaku khusus adapter POS Parfum. Adapter Laundry tetap DISABLED_PENDING_CONTRACT dan tidak berubah. Pengiriman `catalog_key_b64` plaintext pada response v1 dinyatakan LEGACY-INSECURE dan tidak boleh dipakai untuk penerbitan produksi setelah v2 aktif.

### Validasi POSQR-REQ v2
- Parser memvalidasi ukuran payload, versi, urutan field, UUID/identitas, expiry, challenge, request replay, P-256 SPKI, fingerprint SHA-256, dan signature perangkat ECDSA/SHA256.
- Pada first enrollment, Admin menampilkan pairing code yang diturunkan dari canonical request dan public-key fingerprints. Operator membandingkannya dengan kode yang tampil pada POS sebelum menyetujui pengikatan.
- Hanya setelah verifikasi pairing dan signature berhasil, Admin boleh menyimpan device signing SPKI/fingerprint ke record `devices`.
- Pada request berikutnya, fingerprint harus sama dengan key yang tersimpan dan signature harus valid. Pergantian key hanya melalui transfer/revoke dan enrollment ulang yang disahkan.
- ECDH public key per-request wajib tercakup dalam signature perangkat. Jangan percaya public key yang hanya ditempelkan tanpa proof-of-possession.

### Penerbitan POSQR-RES v2
- Adapter POS hanya membaca catalog AES key dari encrypted local key store yang dibuka sementara melalui Android Keystore. Key awal masuk melalui provisioning envelope hasil CI POS yang dienkripsi untuk public key provisioning Admin; Admin App tidak menerima, menyimpan, atau menanam GitHub Actions secret.
- Buat ECDH P-256 ephemeral key pair pada proses penerbitan. Hitung shared secret terhadap request ECDH public key yang sudah tervalidasi.
- Turunkan wrapping key melalui HKDF-SHA256 dengan salt acak dan info/context berlabel versi serta identitas product/tenant/device/request/challenge.
- Bungkus 32-byte AES catalog key memakai AES-256-GCM dengan nonce acak 12 byte dan AAD canonical yang mengikat seluruh identitas, versi katalog, hash asset, dan device-key fingerprint.
- Response membawa envelope version, Admin ephemeral SPKI, salt, IV, ciphertext+tag, catalog version, dan asset SHA-256. Tidak boleh ada field `catalog_key_b64`.
- SigningService menandatangani canonical response lengkap; payload, envelope, dan metadata tidak boleh dimutasi setelah ditandatangani.
- Simpan request/issuance/sequence/audit dalam transaksi yang sama. Jika envelope generation, signature, audit, atau commit gagal, jangan tampilkan QR sukses.

### Penyimpanan dan migrasi
Tabel `devices` menyimpan hanya public key SPKI, fingerprint, waktu binding, dan status trust. Private key perangkat POS tidak pernah masuk Admin App. Penambahan kolom harus memakai Room migration non-destructive dan schema export yang diperbarui.


### Profil kriptografi normatif v2
- Kurva kedua key agreement dan device signing: NIST P-256 / `secp256r1`; encoding public key: X.509 SubjectPublicKeyInfo DER, Base64URL tanpa padding pada wire. Signature perangkat dan Admin: ECDSA with SHA-256, DER signature, Base64URL tanpa padding.
- Canonical request/response: format length-prefixed UTF-8 yang sama dengan codec QR yang sudah ada; urutan field wajib ditetapkan eksplisit pada codec v2. Signature tidak menjadi bagian dari byte yang ditandatangani.
- Pairing code: hitung SHA-256 atas UTF-8 domain separator `POS-PARFUM-PAIRING-V2\n` diikuti canonical request bytes tanpa field `pairing_code` dan `request_signature_b64url`; ambil 4 byte pertama sebagai unsigned big-endian integer, modulo 100000000, lalu format tepat 8 digit dengan leading zero. Masukkan pairing_code ke request final lalu tandatangani seluruh canonical request final tanpa signature. Kedua aplikasi wajib memakai algoritma identik.
- ECDH: POS membuat key pair request-specific P-256 di Android Keystore; Admin membuat key pair ephemeral P-256 per penerbitan. Shared secret diperoleh dari ECDH. Private key request POS dipertahankan sampai response diterapkan atau request expired, lalu dihapus.
- HKDF: HKDF-SHA256 (RFC 5869), IKM = ECDH shared secret, salt = 32 byte acak yang dikirim di envelope, info = UTF-8 `POS-CATALOG-KEY-WRAP-V2\n` diikuti canonical context bytes; output tepat 32 byte.
- Context/AAD canonical: field berurutan `envelope_version`, `product_id`, `tenant_id`, `device_id`, `request_id`, `challenge_id`, `device_signing_key_fingerprint_sha256`, `catalog_version`, `catalog_asset_sha256`. Byte canonical yang sama dipakai sebagai HKDF info suffix dan AES-GCM AAD.
- AES-GCM: AES-256-GCM, nonce/IV 12 byte acak, authentication tag 128 bit disertakan pada ciphertext. Plaintext tepat 32 byte AES catalog key. Reject panjang/encoding/curve/field/order yang tidak tepat.
- Secret sementara (shared secret, HKDF output, decrypted catalog key buffers) dibersihkan best-effort setelah dipakai; jangan log nilai, Base64, atau dump object yang memuatnya.

### P2-A — Bootstrap Kunci Katalog Administrator (wajib sebelum POS Release)

### Format provisioning artifact Admin v1 (normatif)
File artifact UTF-8 JSON dengan field wajib dan tanpa field tambahan:
- `envelope_version`: `POS-CATALOG-ADMIN-PROVISION-V1`
- `product_id`: `POS_PARFUM`
- `catalog_version`: versi asset yang akan dipakai POS
- `catalog_asset_sha256`: 64 karakter lowercase hex
- `recipient_key_fingerprint_sha256`: 64 karakter lowercase hex dari public key provisioning Admin
- `ephemeral_public_key_spki_b64`: Base64 standar tanpa whitespace dari X.509 SPKI P-256 public key CI ephemeral
- `salt_b64`: Base64 standar dari salt acak 32 byte
- `iv_b64`: Base64 standar dari nonce 12 byte
- `ciphertext_b64`: Base64 standar dari ciphertext AES-GCM termasuk tag 16 byte

AAD dan HKDF info suffix menggunakan canonical length-prefixed UTF-8 dengan urutan: `envelope_version`, `product_id`, `catalog_version`, `catalog_asset_sha256`, `recipient_key_fingerprint_sha256`. Domain separator HKDF info adalah UTF-8 `POS-CATALOG-ADMIN-PROVISION-V1\n`. Plaintext tepat 32 byte. Reject JSON duplicate/unknown fields, invalid Base64, malformed SPKI, fingerprint mismatch, ukuran salah, dan tag invalid. File tidak boleh memuat raw key atau signature/plaintext lain.


**Pemisahan tanggung jawab dan alur provisioning:**
1. Administrator membuat pasangan ECDH P-256 khusus provisioning katalog di Android Keystore. Private key non-exportable; aplikasi hanya menampilkan/mengekspor public key SPKI Base64 dan fingerprint SHA-256.
2. Operator memasukkan public key tersebut ke GitHub Actions secret POS bernama `ADMIN_CATALOG_PROVISIONING_PUBLIC_KEY_B64`. Public key bukan rahasia, tetapi harus dipastikan berasal dari instalasi Administrator yang benar.
3. Hanya repositori POS yang menyimpan secret `CENTRAL_CATALOG_PRODUCTION_KEY_B64` (32-byte AES-256). Secret ini dipakai CI untuk mengenkripsi asset katalog dan membuat provisioning envelope untuk Administrator. Jangan membuat secret yang sama di repositori Administrator.
4. CI membuat envelope provisioning memakai ECDH P-256 ephemeral + HKDF-SHA256 + AES-256-GCM, terikat pada fingerprint public key Administrator, envelope version, product_id POS, catalog_version, dan asset SHA-256. CI menerbitkan envelope sebagai artifact terenkripsi terpisah; tidak mencetak plaintext key atau envelope key ke log.
5. Operator mengimpor artifact melalui Android Storage Access Framework ke Administrator. Aplikasi memverifikasi fingerprint target, membuka envelope dengan private key Android Keystore, lalu mengenkripsi kunci katalog untuk penyimpanan lokal memakai kunci AES lokal yang dibuat Android Keystore. Simpan hanya ciphertext, IV, versi, dan metadata aman; jangan simpan plaintext key di Room, DataStore, SharedPreferences, file biasa, backup, atau log.
6. Saat menerbitkan QR POS, Administrator membuka ciphertext lokal hanya sementara di memori, membungkus AES catalog key untuk ECDH request key POS, lalu membersihkan buffer best-effort. Kunci tidak boleh diekspor atau ditampilkan UI.
7. Jika Administrator diganti/reset, public key provisioning berubah. Operator harus memperbarui secret public key dan menghasilkan artifact provisioning baru melalui CI. Jangan menyediakan bypass atau fallback plaintext.

**Batas secret:**
- `CENTRAL_CATALOG_PRODUCTION_KEY_B64`: hanya GitHub Actions secret repositori POS.
- `ADMIN_CATALOG_PROVISIONING_PUBLIC_KEY_B64`: GitHub Actions secret POS berisi public key saja.
- Tidak ada catalog AES secret di repositori Administrator, source code, BuildConfig, APK, QR plaintext, atau Git.
- Build POS Release dan provisioning artifact harus memakai key/catalog version/hash yang sama; mismatch membuat build/issuance gagal tertutup.


### Penolakan
- Tolak key fingerprint berubah, signature perangkat invalid, pairing belum disetujui, ECDH SPKI malformed, envelope tidak lengkap, atau metadata katalog tidak cocok.
- Jangan fallback ke plaintext v1, Debug key, atau kunci hardcoded.
- Jangan mengaktifkan jalur Laundry atau mengubah kontrak Laundry.
- Secret produksi POS baru boleh diprovisikan setelah test interop v2 kedua aplikasi lulus.
