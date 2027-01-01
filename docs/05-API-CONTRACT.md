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
- Bootstrap membuat keypair Administrator Signing Key recoverable ECDSA P-256 melalui JCA. Private key PKCS#8 langsung dienkripsi lokal menggunakan AES-256-GCM; kunci pembungkusnya dilindungi Android Keystore. Kunci legacy non-exportable hanya berlaku untuk identitas lama yang sudah ada.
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
- `REVOKED`/`SUSPENDED`/`REJECTED` yang masih ada di tabel `devices` tidak dapat diotorisasi otomatis.
- Jika perangkat `REJECTED` sudah dihapus melalui `DeleteRejectedDevice`, request pendaftaran baru berikutnya dengan identitas instalasi (`deviceId`) yang sama diperlakukan sebagai registrasi baru berstatus `PENDING`.

**ChangeDeviceStatus**
Request: deviceRef, action (AUTHORIZE/SUSPEND/REJECT/REVOKE), reason, reauthenticationProof.
Response: status, occurredAt, auditEventId.

Aturan `REJECT`:
- Hanya berlaku untuk perangkat berstatus `PENDING` (belum memiliki lisensi aktif/terbit).
- Mengubah `devices.status` menjadi `REJECTED`, mencatat `device_binding_history` (`action = REJECTED`, `previous_status = PENDING`, `new_status = REJECTED`) serta `audit_events` (`DEVICE_REJECTED`) dalam satu transaksi atomik.

**RecoverRevokedDevice**
Request: deviceRef (`devices.id`), reason, reauthenticationProof. *(Tidak membutuhkan QR Request atau QR Response baru.)*
Response: device (status `ACTIVE`, `deviceId`, `productId`, `tenantId`, `signingPublicKeySpkiB64`/fingerprint, dan binding lama `id` tetap identik), bindingHistoryId, occurredAt, auditEventId.

Validasi pemulihan `REVOKED`:
- `reauthenticationProof` wajib sah & belum kedaluwarsa; `reason` wajib non-kosong.
- `device` ditemukan dan wajib berstatus `REVOKED`.
- `product` dan `tenant` ditemukan, keduanya berstatus `ACTIVE`, dan binding `product_id`/`tenant_id` cocok persis dengan `device`.
- Identitas & kunci lama (`device_id`, `product_id`, `tenant_id`, `signing_public_key_spki_b64`/fingerprint, dan `devices.id`) wajib dipertahankan tanpa diubah; tolak bila `device_id` bentrok dengan binding aktif lain.
- Validasi kelayakan lisensi & kuota wajib dilakukan sebelum commit (mengikuti `DeviceRegistryPolicy.evaluateDeviceQuota`): tenant harus memiliki hak langganan aktif yang berlaku (`ACTIVE`/`TRIAL`/`GRACE` belum kedaluwarsa) dan `activeDevices + 1 <= max_devices` (model non-`STANDARD_SUBSCRIPTION` atau tanpa paket/kuota valid ditolak fail-closed).
- Jika salah satu syarat tidak terpenuhi, pemulihan **ditolak** (status perangkat tetap `REVOKED`, tidak menambah mutasi sukses, error domain dikembalikan, dan kegagalan sensitif dicatat sesuai kebijakan audit).
- Jika seluruh syarat lulus: dalam satu transaksi Room, ubah `devices.status = ACTIVE` (perbarui `authorized_at` & `updated_at`, tanpa menghapus `revoked_at` historis), tambahkan entri baru `device_binding_history` (`action = REACTIVATED`, `previous_status = REVOKED`, `new_status = ACTIVE`), serta catat `audit_events` (`DEVICE_RECOVERED`). Seluruh riwayat revoke sebelumnya di `device_binding_history` dan `audit_events` **tidak boleh dihapus**.

**DeleteRejectedDevice**
Request: deviceRef (`devices.id`), reason, reauthenticationProof. *(Wajib diawali dialog konfirmasi eksplisit pada UI.)*
Response: deletedDeviceInternalId, deviceId, productId, tenantId, occurredAt, auditEventId.

Validasi dan aturan penghapusan `REJECTED`:
- `reauthenticationProof` wajib sah; konfirmasi eksplisit dan `reason` wajib tersedia.
- `device` ditemukan dan wajib berstatus `REJECTED` (tolak `CONFLICT`/`VALIDATION_ERROR` untuk status `PENDING`, `ACTIVE`, `SUSPENDED`, atau `REVOKED`).
- Wajib memeriksa sebelum mutasi bahwa tidak ada `license_records` dengan `device_id_ref = device.id` serta tidak ada `device_binding_history` milik perangkat lain dengan `related_device_id_ref = device.id`; jika masih ada, tolak (`CONFLICT`).
- Operasi atomik dalam satu transaksi Room:
  1. Catat `audit_events` (`DEVICE_DELETED`, `entity_type = devices`, `entity_id = device.id`, `outcome = SUCCESS`, metadata aman memuat snapshot `deviceId`, `productId`, `tenantId`, `previousStatus = REJECTED`, `reason`).
  2. Bersihkan hanya entri `device_binding_history` yang milik langsung perangkat `REJECTED` tersebut (`device_id_ref = device.id`), lalu hapus row dari `devices`.
  3. **Dilarang** menghapus data `tenants`, `payments`, `payment_allocations`, `subscriptions`, `license_records`, `issuance_requests`, `credit_lots`, `credit_ledger`, histori perangkat lain, ataupun baris `audit_events` secara fisik.
- Pasca penghapusan, perangkat dengan `deviceId` yang sama boleh mengajukan pendaftaran baru melalui QR Request berikutnya (`RegisterOrResolveDevice` membuat record `PENDING` baru).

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

Error: NOT_FOUND, BINDING_MISMATCH, DEVICE_LIMIT_REACHED, DEVICE_NOT_AUTHORIZED, SUBSCRIPTION_INACTIVE, PRODUCT_DISABLED, ADAPTER_UNAVAILABLE, RECOVERY_NOT_AUTHORIZED, CONFLICT, VALIDATION_ERROR, STORAGE_FAILURE.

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

Semua mutasi administratif penting harus menghasilkan event yang dapat ditelusuri: product/tenant create-update-status, device authorize-suspend-reject-revoke-recover-delete-transfer, plan/entitlement create-update-deactivate, subscription activate-renew-plan-change-expire-grace-suspend-cancel, payment verify-reject-allocation, credit grant-adjust-reversal, license issue-suspend-revoke, key lifecycle, bootstrap, PIN/recovery, backup/restore. Untuk perubahan status/konfigurasi, metadata aman menyimpan nilai before/after atau snapshot ringkas yang diperlukan untuk audit. Seluruh entri `audit_events` bersifat append-only dan tidak pernah dihapus secara fisik meskipun perangkat `REJECTED` dihapus dari `devices`.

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
- Backup database (`SBADM-BKP`) tidak berisi private key; pemulihan identitas signing key recoverable dilakukan melalui file cadangan kunci terenkripsi terpisah (`SBADM-KEY`).
- Recovery perangkat baru tanpa cadangan kunci lama tetap memerlukan Root authorization terhadap Administrator Signing Key baru.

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

**Bukti implementasi aktual pada `Platform-Administrator-app` (disinkronkan dengan Addendum P2 / P2-A / P2-C di akhir dokumen ini):**
- **Jalur parser yang didukung Admin App (`MultiProductQrParser`):**
  - `POSQR-REQ|v2|<base64url-payload-tanpa-padding>|<base64url-signature-tanpa-padding>` (`PosV2QrParser`): jalur **wajib** untuk binding perangkat (`BindPosTenantAndDeviceFromQrUseCase`) dan penerbitan produksi (`IssuePosQrResponseUseCase.issueForPosV2`).
  - `POSQR-REQ|v1|<base64url-payload-tanpa-padding>` (`PosLegacyQrParser`): parser dipertahankan hanya untuk kompatibilitas diagnostik/legacy read-only; ditolak pada binding perangkat dan penerbitan produksi v2.
- **Canonical payload Request (`<keyByteLength>:<key>=<valueByteLength>:<value>\n`, panjang dalam byte UTF-8):**
  - 11 field dasar (urutan tepat): `schema_version`, `request_id`, `challenge_id`, `issued_at`, `expires_at`, `product_id`, `tenant_id`, `device_id`, `device_fingerprint`, `request_type`, `current_sequence`.
  - 6 field tambahan POS v2 (urutan tepat): `device_signing_public_key_spki_b64`, `device_signing_key_fingerprint_sha256`, `request_ecdh_public_key_spki_b64`, `catalog_version`, `catalog_asset_sha256`, `pairing_code`.
  - Signature request v2 (ECDSA P-256 / `SHA256withECDSA`, format DER Base64URL tanpa padding) diverifikasi terhadap `device_signing_public_key_spki_b64`.
  - `request_digest` di `IssuePosQrResponseUseCase.computeRequestDigest` dan `PosParfumAdapter.computeRequestDigest` sekarang konsisten menghash **17 field** untuk `POS_V2` dan 11 field untuk legacy/Laundry v1.
  - `request_id` adalah UUID; `challenge_id` berasal dari 32 byte `SecureRandom`, Base64URL tanpa padding; TTL maksimum 600.000 ms; `product_id` wire aktual: `pos-parfum-refill` (dipetakan kanonis ke `POS_PARFUM` di DB Admin).
- **Hasil pemeriksaan lintas repository:** source RELEASE POS `nizamkhadijah-ind/Pos-parfum-refil` telah diperiksa. `PlatformQrLicenseEnvironment.kt` menanam `ADMIN_KEY_ID = adm-5633038704d0` dan public key SPKI yang sesuai dengan pinning pada Admin App. Pemeriksaan ini mengonfirmasi identitas key yang dipin; pengujian QR Request/Response end-to-end pada APK RELEASE fisik tetap wajib dilakukan sebelum status interoperabilitas produksi dinyatakan lulus.
- Format POS tidak otomatis menjadi kontrak Laundry. Kontrak Laundry tetap di Bagian 4.3 (`DISABLED_PENDING_CONTRACT`).

- **Kontrak QR Response POS aktual di Admin App (`PosParfumAdapter`, `PosQrResponseCodec`, `PosCatalogKeyEnvelopeCodec`):**
  - **Response v1 (`POSQR-RES|v1|<payload-b64url>|<signature-b64url>`):** 16 field wajib length-prefixed UTF-8 dengan urutan tepat (`schema_version` = `v1`, `response_id`, `request_id`, `challenge_id`, `product_id` = `pos-parfum-refill`, `tenant_id` = UUID POS persis, `device_id`, `license_id`, `plan_code`, `subscription_status`, `entitlements`, `issued_at`, `valid_from`, `valid_until`, `sequence_number`, `key_id`) + opsional `catalog_version`, `catalog_asset_sha256`. **Field `catalog_key_b64` plaintext DILARANG dan ditolak fail-closed pada seluruh jalur produksi.**
  - **Response v2 (`POSQR-RES|v2|<payload-b64url>|<signature-b64url>`):** 16 field dasar (`schema_version` = `v2`) + 8 field envelope kunci katalog terenkripsi (ECDH P-256 + HKDF-SHA256 + AES-256-GCM) sesuai Addendum P2-A/P2-C. Wajib digunakan bila entitlement `CENTRAL_CATALOG` aktif.
  - Signature response: ECDSA P-256 / `SHA256withECDSA` format DER Base64URL tanpa padding atas `canonicalResponseBytes`; verifikasi memakai public key `X.509 SPKI`.
- POS memvalidasi signature, request aktif, binding, expiry, replay, dan sequence rollback.
- Response idempotent; scan ulang tidak menggandakan masa aktif atau sequence baru (dan pada retry v2, `catalogEnvelope` ikut direkonstruksi).

**Status Implementasi & Provisioning Trusted Public Key:**
- `VerifiedPosTrustedKeyProvisioningGate` menggantikan bind default `PendingPosTrustedKeyProvisioningGate` di `SecurityModule` dengan penyimpanan attestation publik persisten (`SharedPreferences`, tanpa private key, tanpa perubahan schema Room v2).
- Default tetap **fail-closed (`SIGNING_UNAVAILABLE`)** sampai operator memverifikasi kecocokan `key_id`, public key `X.509 SPKI`, dan SHA-256 fingerprint yang tertanam di POS melalui PIN re-auth + self-test `signPosCanonicalResponse` / `PosQrSignatureVerifier`.
- **Peringatan rotasi kunci:** Build RELEASE POS saat ini mem-pin `adm-5633038704d0` (`SHA256withECDSA`, `X.509 SPKI`). Jika Administrator membuat/mengaktifkan identitas signing key baru, public key tertanam pada `Pos-parfum-refil` wajib diperbarui dan APK POS wajib di-rebuild serta didistribusikan ulang sebelum menerima signature dari identitas baru.
- `ProductRegistryPolicy` kini memakai gate berbasis prasyarat (`PosActivationPrerequisites`): `POS_PARFUM` tidak dapat diaktifkan manual; tetap tertahan sampai kontrak RELEASE `Pos-parfum-refil` terverifikasi, adapter aktif, signing key aktif tersedia, dan trusted key POS cocok. `LAUNDRY_MANAGEMENT` tetap terkunci `DISABLED_PENDING_CONTRACT`.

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
- Interface `SigningService` tidak mengekspos private key bytes atau objek `PrivateKey`.
- `key_id` kunci baru diturunkan secara deterministik: `adm-` + 12 karakter pertama SHA-256 hex lowercase dari byte X.509 SPKI yang dinormalisasi; validasi selalu membandingkan fingerprint lengkap.
- Private key Admin recoverable (ECDSA P-256, PKCS#8) disimpan terenkripsi lokal (AES-256-GCM) dengan kunci pembungkus Android Keystore di internal app storage (`RecoverableSigningKeyStore`). Alias legacy `admin_signing_*` tetap dipertahankan tanpa penghapusan/migrasi diam-diam.
- Satu-satunya jalur ekspor private key adalah file cadangan kunci terenkripsi dan terautentikasi (`SBADM-KEY`, Argon2id 19 MiB / 2 iter / p=1 / 32 byte + AES-256-GCM + AAD seluruh header) yang diekspor pemilik melalui SAF.
- Root private key tetap offline.
- Jika signing gagal atau trusted public key POS belum ter-provision (`PosTrustedKeyProvisioningGate`), error `SIGNING_UNAVAILABLE` (fail-closed).
- Untuk kompatibilitas dengan implementasi POS yang telah diaudit: `signPosCanonicalResponse` menandatangani `canonicalResponseBytes` (length-prefixed UTF-8) memakai ECDSA P-256 / `SHA256withECDSA` format DER Base64URL tanpa padding, kompatibel dengan `EcdsaQrSignatureVerifier` (`X.509 SPKI`) di POS. `SigningService.sign(...)` umum tetap fail-closed untuk produk/kontrak lain yang belum disetujui.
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
- Private key tidak disimpan dalam backup database `SBADM-BKP`. Untuk memulihkan identitas Administrator Signing Key recoverable yang sama, gunakan alur cadangan/pemulihan kunci terenkripsi terpisah (`SBADM-KEY`, validasi header → GCM/AAD → PKCS#8 & SPKI → challenge sign/verify → fingerprint & `key_id` → reauth PIN → konfirmasi penggantian → simpan terenkripsi lokal + audit atomik).

### Administrator Recovery
- Jika file `SBADM-KEY` valid tersedia, pulihkan pasangan kunci recoverable yang sama melalui `RecoverableSigningKeyStore`; verifikasi PKCS#8/SPKI, challenge sign/verify, `key_id`, dan fingerprint sebelum mengganti key aktif. Jika tidak ada file valid, buat keypair Administrator Signing Key recoverable baru melalui JCA dan simpan private key terenkripsi lokal dengan kunci pembungkus Android Keystore.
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
- Adapter POS memperoleh catalog AES key dari material kunci yang ditanam pada APK Administrator saat build melalui secret `ADMIN_CATALOG_PRODUCTION_KEY_B64`. Kunci hanya digunakan sementara di memori untuk membungkus envelope bagi perangkat POS; tidak ada provisioning envelope impor atau encrypted local key store Admin. Risiko ekstraksi kunci dari APK Administrator diterima untuk MVP.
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

### P2-A — Kunci Katalog Tertanam pada APK Administrator (menggantikan rancangan provisioning sebelumnya)

**Keputusan arsitektur:** hanya ada satu perangkat Administrator yang dikelola pemilik. Kunci AES-256 katalog produksi ditanam ke APK Administrator saat build. Risiko kunci dapat diekstrak dari APK melalui reverse engineering diterima secara sadar untuk MVP. Ini adalah kompromi operasional, bukan klaim bahwa kunci aman dari pemilik APK yang berniat membongkarnya.

**Alur kunci:**
1. GitHub Actions repositori Administrator menerima secret `ADMIN_CATALOG_PRODUCTION_KEY_B64` berisi tepat 32 byte AES-256 dalam Base64.
2. Build memasukkan kunci ke artefak APK Administrator melalui mekanisme generated asset/source saat build. Nilai secret tidak boleh ditulis ke Git, log, output build, atau artifact selain APK final yang memang memuatnya.
3. Repositori POS memakai secret `CENTRAL_CATALOG_PRODUCTION_KEY_B64` dengan nilai byte yang sama hanya saat pipeline mengenkripsi asset katalog. Kunci tidak ditanam ke APK POS.
4. Kedua pipeline memvalidasi panjang kunci 32 byte dan fingerprint SHA-256 kunci yang sama dengan fingerprint metadata katalog. Fingerprint bukan pengganti kunci dan tidak boleh dipakai untuk menurunkan kunci.
5. Administrator menggunakan kunci tertanam hanya di memori untuk menerbitkan envelope katalog yang terikat pada perangkat POS. Kunci tidak ditampilkan UI, tidak ditulis ke database/backup/log, dan buffer sementara dibersihkan best-effort.
6. POS tetap membuka envelope hanya dengan ECDH private key request yang sesuai, setelah memverifikasi tanda tangan Administrator, identitas, expiry, challenge, replay, metadata katalog, dan GCM tag.

**Batas keamanan:**
- Secret GitHub Actions Administrator: `ADMIN_CATALOG_PRODUCTION_KEY_B64`.
- Secret GitHub Actions POS: `CENTRAL_CATALOG_PRODUCTION_KEY_B64`, harus berisi byte yang sama.
- Kunci hanya tertanam pada APK Administrator; tidak ada kunci plaintext dalam APK POS.
- Tidak ada provisioning artifact, provisioning public key, import file, atau provisioning ECDH key pair Administrator.
- Rotasi kunci memerlukan pembaruan kedua Actions secrets dan penerbitan ulang asset katalog serta APK Administrator yang cocok. Versi/hash/fingerprint tidak cocok harus ditolak fail-closed.
- Kunci yang tertanam dapat diekstrak dari APK Administrator. Obfuscation boleh mempersulit inspeksi kasual tetapi tidak boleh disebut sebagai perlindungan kriptografis.
- Jangan pernah mengirim kunci sebagai `catalog_key_b64` plaintext dalam QR. Tetap gunakan pembungkusan ECDH P-256 + HKDF-SHA256 + AES-256-GCM pada response v2.


## P2-C — Aktivasi dan Pengiriman Kunci Katalog dalam Satu Pertukaran QR

Tidak ada QR provisioning katalog terpisah, file import, atau provisioning public key. Satu QR Request POS dan satu QR Response Admin menyelesaikan aktivasi; envelope katalog hanya disertakan jika entitlement CENTRAL_CATALOG aktif.

### POS QR Request v2

Wire: `POSQR-REQ|v2|<canonical-payload-base64url>`.

Urutan field canonical wajib:
1. `schema_version`
2. `request_id`
3. `challenge_id`
4. `issued_at`
5. `expires_at`
6. `product_id`
7. `tenant_id`
8. `device_id`
9. `device_fingerprint`
10. `request_type`
11. `current_sequence`
12. `device_signing_public_key_spki_b64`
13. `device_signing_key_fingerprint_sha256`
14. `request_ecdh_public_key_spki_b64`
15. `catalog_version`
16. `catalog_asset_sha256`
17. `pairing_code`
18. `request_signature_b64url`

- Public key SPKI memakai DER/Base64URL tanpa padding. Stable device signing key P-256 non-exportable disimpan di Android Keystore; request ECDH P-256 dibuat khusus per request.
- `catalog_version` dan `catalog_asset_sha256` dibaca dari metadata aset katalog lokal dan ikut ditandatangani agar Admin membungkus kunci untuk aset yang benar.
- Pairing code 8 digit dihitung dari SHA-256 UTF-8 domain `POS-PARFUM-PAIRING-V2\n` + canonical 16 field pertama. Ambil 4 byte pertama sebagai unsigned big-endian, modulo 100.000.000, format 8 digit.
- Device menandatangani canonical 17 field pertama (termasuk pairing_code), tanpa field signature. Admin wajib memverifikasi proof-of-possession dan pairing code.
- Idempotency digest memasukkan semua field bertanda tangan termasuk pairing_code, tetapi mengecualikan byte ECDSA signature yang bersifat nondeterministik.
- Admin menampilkan pairing code; POS juga menampilkannya. Operator wajib membandingkan sebelum menekan aksi pengikatan. Mismatch membatalkan proses.
- Admin menyimpan SPKI perangkat pada `devices.signing_public_key_spki_b64`. Perubahan key ditolak; pemindahan/pergantian perangkat harus melalui proses revoke/transfer eksplisit.

### QR Response Admin

**Jika entitlement CENTRAL_CATALOG aktif**, wire memakai `POSQR-RES|v2|<canonical-payload-base64url>|<signature-base64url>`. Urutan 16 field lisensi wajib diikuti 8 field envelope berikut:
1. `envelope_version`
2. `admin_ephemeral_public_key_spki_b64url`
3. `salt_b64url`
4. `iv_b64url`
5. `ciphertext_with_tag_b64url`
6. `catalog_version`
7. `catalog_asset_sha256`
8. `key_fingerprint_sha256`

- Signature ECDSA P-256/SHA-256 Admin melindungi seluruh canonical response termasuk envelope.
- Admin memakai kunci AES-256 katalog yang tertanam hanya pada APK Admin dan hanya sementara di memori. Kunci plaintext tidak pernah dimasukkan ke QR, database, backup, atau log.
- Envelope mengikat product, tenant, device, request, challenge, fingerprint signing key perangkat, versi katalog, dan SHA-256 aset katalog.
- POS memverifikasi signature Admin, request/challenge, tenant/device, expiry, sequence, entitlement, metadata katalog, fingerprint kunci, dan GCM tag sebelum menerapkan aktivasi.
- POS membuka envelope memakai private ECDH request yang masih tersimpan di Android Keystore. Private key baru dihapus setelah transaksi aktivasi berhasil commit. Jika unwrap, penyimpanan key, atau transaksi gagal, aktivasi tidak boleh dianggap berhasil; key yang sudah sempat disimpan dibersihkan sebagai kompensasi dan private ECDH dipertahankan agar response yang sama dapat dicoba ulang.
- Kunci katalog disimpan melalui penyimpanan terenkripsi yang terikat Android Keystore; buffer shared secret, HKDF key, dan plaintext key dibersihkan best-effort.

**Jika entitlement CENTRAL_CATALOG tidak aktif**, Admin mengirim response v1 biasa tanpa envelope dan tanpa `catalog_key_b64`. POS hanya menerima response v1 untuk request v2 bila response tidak memberikan entitlement katalog pusat. Jika entitlement katalog aktif, response v1 tanpa envelope ditolak. Build Release selalu menolak `catalog_key_b64` plaintext; dukungan plaintext hanya untuk simulasi DEBUG.

### Profil kriptografi normatif

- Curve: NIST P-256 / `secp256r1`; public key: X.509 SubjectPublicKeyInfo DER, Base64URL tanpa padding.
- Signature request dan response: ECDSA/SHA-256, DER, Base64URL tanpa padding.
- Canonical bytes: length-prefixed UTF-8 dengan urutan field eksplisit di atas.
- ECDH: POS request-specific key × Admin ephemeral response key.
- HKDF: RFC 5869 HKDF-SHA256; salt 32 byte; info UTF-8 `POS-CATALOG-KEY-WRAP-V2\n` + canonical context bytes; output 32 byte.
- AAD/context order: `envelope_version`, `product_id`, `tenant_id`, `device_id`, `request_id`, `challenge_id`, `device_signing_key_fingerprint_sha256`, `catalog_version`, `catalog_asset_sha256`.
- AES-256-GCM: IV 12 byte, tag 128 bit, plaintext tepat 32 byte catalog key. Semua ukuran, encoding, fingerprint, versi, curve, dan tag diverifikasi fail-closed.

### Retry, penyimpanan, dan batas produk

- Retry request yang sama idempotent: Admin mengembalikan canonical response dan signature tersimpan yang sama; tidak membuat subscription duration atau sequence baru. Snapshot lisensi boleh menyimpan canonical payload Base64URL karena isinya hanya claim dan ciphertext envelope, bukan plaintext key.
- Jika POS belum berhasil commit, private ECDH request tetap tersedia untuk membuka response yang sama. Setelah commit sukses, private ECDH dihapus.
- Tidak ada QR kedua, provisioning artifact, import file, atau fallback plaintext.
- Laundry adapter tetap `DISABLED_PENDING_CONTRACT`.
- Urutan UI: POS tampilkan QR Request + pairing code → Admin scan dan validasi → operator cocokkan pairing code → Admin tampilkan satu QR Response → POS tempel/pindai response satu kali → aktivasi dan katalog diterapkan sesuai entitlement.

Status: implementasi lintas repository sedang diverifikasi melalui CI dan uji perangkat fisik.


### 3.2-A Pemulihan Tenant CLOSED

**ReopenClosedTenant**

Request:
- tenantId
- reason (wajib, setelah trim tidak boleh kosong)
- administratorReauthentication (PIN transient; tidak disimpan/log)

Response:
- tenantId
- centralBusinessId
- productId
- previousStatus = CLOSED
- status = ACTIVE
- reopenedAt
- auditEventId

Validasi dan aturan:
- Hanya Admin terautentikasi yang dapat menjalankan use case ini dari Detail Tenant.
- Hanya menerima tenant yang saat transaksi dibaca masih berstatus CLOSED; status lain menghasilkan CONFLICT.
- Tidak mengubah tenant_id, centralBusinessId, product_id, customer_model, atau data identitas tenant.
- PIN salah/lockout, alasan kosong, tenant tidak ditemukan, atau kegagalan audit menggagalkan seluruh mutasi.
- Update tenant dan pencatatan audit `TENANT_REOPENED` wajib atomik dalam satu transaksi Room; audit menyimpan status sebelum/sesudah, aktor, waktu, dan alasan, tanpa PIN.
- `ChangeTenantStatus` umum tetap tidak boleh membuka tenant CLOSED.
- `CreateOrResolveTenantFromProductRequest` dan QR binding wajib menolak tenant CLOSED dengan error domain `TENANT_CLOSED`; QR tidak pernah memicu pemulihan otomatis.
- Setelah dibuka, QR Request dapat melanjutkan registrasi perangkat hanya jika seluruh validasi perangkat, binding, lisensi, entitlement, dan kuota lulus.

Error: NOT_FOUND, CONFLICT, TENANT_CLOSED, REAUTH_REQUIRED, AUTHENTICATION_FAILED, VALIDATION_ERROR, STORAGE_FAILURE.
