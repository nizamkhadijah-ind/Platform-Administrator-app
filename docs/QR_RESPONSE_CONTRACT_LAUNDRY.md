# QR Response Contract — Laundry Management

**Contract ID:** SBQR-LAUNDRY-RES  
**Wire protocol version:** 1  
**Claims schema version:** 2  
**Status:** FINAL NORMATIVE CONTRACT — 29 December 2026  
**Applies to:** Platform Administrator App issuer and Zamira Wash / Laundry Management consumer  
**Product ID:** `LAUNDRY_MANAGEMENT`

This contract is Laundry-specific. It does not change or replace the existing POS Parfum `POSQR-RES|v1|` contract.

## 1. Security and compatibility decisions

1. The QR Response is one signed object: the ECDSA signature covers the complete RFC 8785 JCS canonical JSON claims payload, including all activation-binding fields.
2. The H2 license claims schema is versioned forward to **schema v2**. Its ten existing v1 license fields retain their meanings; v2 adds one required `activation_binding` object. Schema v1 remains readable for backward compatibility, but a new tenant activation QR Response MUST use schema v2.
3. This avoids two signatures and avoids weakening the existing strict H2 parser. Do not append binding fields to schema v1 and do not make the parser accept arbitrary unknown fields.
4. `business_id` is the product-owned `tenant_id` and MUST equal `businesses.id`. `central_business_id` is a separate Admin App identity and MUST never replace `business_id` or `tenant_id`.
5. POS wire format, POS serializer, POS signer, and POS trusted-key behavior are out of scope and MUST NOT be changed by this contract.

## 2. Exact wire envelope

The wire string MUST contain exactly four pipe-separated segments:

```text
SBQR-RES|v1|<base64url-claims-no-padding>|<base64-signature-der>
```

Rules:

- Prefix: exact ASCII string `SBQR-RES|v1|`.
- Segment 1: Base64URL without padding of the UTF-8 bytes of the JCS canonical claims JSON.
- Segment 2: RFC 4648 standard Base64 **with canonical padding** of the ASN.1 DER ECDSA signature.
- No whitespace, line breaks, extra delimiters, trailing data, or additional segments.
- Payload and signature encodings MUST be canonical: decode then re-encode must reproduce the exact input segment.
- The payload bytes MUST decode as strict UTF-8. Reject malformed UTF-8 and BOM.
- The decoded JSON bytes MUST already be byte-for-byte RFC 8785 JCS canonical JSON. Do not silently normalize a non-canonical payload before accepting it.
- Preserve the decoded claims JSON exactly as `rawClaimsJson`; do not deserialize and reserialize it before signature verification.

### 2.1 Size limits

The Admin App QR generator currently uses QR Code error correction level **M**. Keep that level for this contract.

| Limit | Maximum |
|---|---:|
| Complete wire string, UTF-8 bytes | 2,200 |
| Decoded claims JSON, UTF-8 bytes | 1,500 |
| DER ECDSA P-256 signature | 72 bytes |
| Standard Base64 signature segment | 96 characters |

The issuer MUST refuse to display or export a QR if any limit is exceeded. It MUST NOT truncate claims, drop entitlement fields, downgrade error correction, or emit an unsigned fallback. The consumer MUST enforce the same limits before allocating/parsing large buffers.

## 3. Signature contract

- Algorithm identifier: exact string `ECDSA_P256_SHA256`.
- JCA algorithm: `SHA256withECDSA`.
- Curve: NIST P-256 / secp256r1.
- Signature representation: ASN.1 DER `SEQUENCE(INTEGER r, INTEGER s)`, strict canonical DER, 8–72 bytes.
- Signature input: the exact decoded canonical JCS claims bytes, not the Base64URL text and not the complete envelope.
- Signature segment: standard RFC 4648 Base64 with canonical padding. This intentionally matches the existing H2 verifier; it is not the POS Base64URL signature encoding.
- The signing private key MUST remain non-exportable in Android Keystore on the Admin App.
- `signing_key_id` identifies a pinned/trusted public key in the Laundry consumer. Unknown, revoked, or unprovisioned keys fail closed.
- The signature algorithm and signing key ID are themselves inside the signed `activation_binding` object.

## 4. Claims JSON schema v2

The payload is one JSON object with exactly these eleven top-level fields. Unknown, missing, duplicate, or incorrectly typed fields MUST be rejected.

| Field | Type | Rule |
|---|---|---|
| `schema_version` | integer | Exactly `2`. |
| `business_id` | string | Canonical UUID; MUST equal `activation_binding.tenant_id` and the local `businesses.id`. |
| `central_license_id` | string | Canonical UUID issued by Admin App; stable license identity. |
| `license_status` | string | Exactly `ACTIVE` for a newly issued activation response. |
| `package_code` | string or null | Configured Admin plan/package code; never invent a default. |
| `license_version` | integer | Positive, monotonically increasing for the same license identity; distinct from device `sequence_number`. |
| `issued_at` | integer | UTC epoch milliseconds; response/license issuance time. |
| `valid_until` | integer or null | If non-null, strictly greater than `issued_at`. |
| `last_validated_at` | integer | UTC epoch milliseconds; for initial issuance MUST equal `issued_at`. |
| `feature_entitlements_snapshot` | object | Existing H2 entitlement snapshot contract; see §4.2. |
| `activation_binding` | object | Required v2 request/tenant/device/response binding; exact fields in §4.1. |

All integer timestamps and counters MUST be canonical JSON integers within the IEEE-754 safe integer range already enforced by H2. Do not encode timestamps as floating-point numbers or strings.

### 4.1 activation_binding — exact fields

The object MUST contain exactly these seventeen fields:

| Field | Type | Rule |
|---|---|---|
| `product_id` | string | Exactly `LAUNDRY_MANAGEMENT`. |
| `tenant_id` | string | Canonical UUID created by Zamira; exact same value as QR Request `tenant_id` and top-level `business_id`. |
| `central_business_id` | string | Canonical UUID from Admin App `tenants.id`; MUST remain distinct from `tenant_id`. |
| `device_id` | string | Exact value from the validated QR Request. |
| `device_fingerprint` | string | Exact lowercase 64-character SHA-256 hex fingerprint from the validated QR Request. |
| `request_id` | string | Canonical UUID; exact match to the pending QR Request. |
| `challenge_id` | string | Exact Base64URL-no-padding challenge from the QR Request; decodes to exactly 32 bytes. |
| `request_type` | string | Exactly `REGISTER_TENANT` for the current M7-03 request contract. |
| `request_issued_at` | integer | Exact `issued_at` echoed from the QR Request, UTC epoch milliseconds. |
| `request_expires_at` | integer | Exact `expires_at` echoed from the QR Request, UTC epoch milliseconds. |
| `current_sequence` | integer | Exact non-negative sequence echoed from the QR Request. |
| `response_id` | string | New canonical UUID; stable idempotency identity for this issued response. |
| `response_expires_at` | integer | MUST equal `request_expires_at`; response cannot outlive its originating challenge. |
| `sequence_number` | integer | Positive device-binding sequence and MUST be strictly greater than `current_sequence`. |
| `customer_model` | string | Exactly `STANDARD_SUBSCRIPTION` or `PERFUME_PARTNER_CREDIT`; must match the Admin tenant registry. |
| `signing_key_id` | string | Key identifier matching `^[A-Za-z0-9._-]{4,64}$`; must resolve to the pinned public key. |
| `signature_algorithm` | string | Exactly `ECDSA_P256_SHA256`. |

Binding and time invariants:

1. `tenant_id == business_id == QR Request.tenant_id`.
2. `central_business_id` MUST equal the Admin App tenant record's internal `tenants.id`; it is never substituted for `tenant_id`.
3. `product_id`, `tenant_id`, `device_id`, `device_fingerprint`, `request_id`, `challenge_id`, `request_type`, `request_issued_at`, `request_expires_at`, and `current_sequence` MUST exactly match the validated QR Request.
4. `request_issued_at < request_expires_at`; request TTL MUST be no more than 600,000 ms.
5. `request_issued_at <= issued_at < request_expires_at`. A response generated after request expiry MUST NOT be issued.
6. `response_expires_at == request_expires_at`. The consumer rejects the response at or after that timestamp.
7. `sequence_number > current_sequence`. Device sequence is not interchangeable with `license_version`.
8. The consumer MUST compare the response to the locally persisted pending request, not merely trust self-consistent values carried by the response.
9. If `businesses.central_business_id` is null, set it only after all signature and binding checks pass. If it is already equal, handle a retry idempotently. If it contains a different value, reject without mutation.
10. A repeated `response_id` / `request_id` MUST NOT extend a license, increment a sequence, or duplicate activation. A different payload reusing either identity is a conflict/replay.

### 4.2 feature_entitlements_snapshot

Retain the current H2 snapshot schema and strictness:

- `order_create` is required.
- `order_create.enabled` is a JSON boolean.
- `order_create.mode` is exactly `UNLIMITED` or `PARTNER_CREDIT`.
- Unknown fields, duplicate keys, prohibited features, and unsupported values remain rejected.
- The optional snapshot `schema_version` behavior already documented by H2 remains unchanged.

Commercial mapping:

- `STANDARD_SUBSCRIPTION` uses `UNLIMITED`.
- During the agreed 14-day Premium demo, either customer model may receive `UNLIMITED` for the demo entitlement.
- After the demo, `PERFUME_PARTNER_CREDIT` uses `PARTNER_CREDIT`; one successful order consumes one eligible partner credit through the existing E11–E15 ledger.
- Subscription must never consume partner credit. Partner credit must never be represented as subscription duration.
- Package prices, paid subscription durations, and credit top-up ratios remain Admin-configured; the QR contract does not invent them.

## 5. Admin issuer requirements

1. Accept only a QR Request parsed and validated by the Laundry adapter.
2. Keep Laundry disabled until the complete Laundry adapter implementation and cross-app tests pass.
3. Resolve tenant idempotently using `product_id + tenant_id`; create/resolve `central_business_id` internally.
4. Resolve and validate device binding and customer model before issuance.
5. Build claims schema v2 using the exact field names/types above.
6. Serialize claims with RFC 8785 JCS; verify the output fits the 1,500-byte claims limit.
7. Sign those exact JCS bytes through Android Keystore using ECDSA P-256/SHA-256 DER.
8. Encode payload Base64URL without padding and signature standard Base64 with canonical padding.
9. Construct exactly `SBQR-RES|v1|payload|signature`; enforce the 2,200-byte wire limit and QR error correction M.
10. Persist issuance, sequence/idempotency, and audit atomically before presenting success. Signing or persistence failure MUST NOT produce a success QR.
11. Do not reuse POS-only `PosQrResponseCodec`, POS field order, POS product ID, or POS-specific signing gate as a Laundry implementation.

## 6. Laundry consumer requirements

1. Decode the exact four-segment envelope and enforce all wire/payload/signature size limits before parsing.
2. Strictly decode Base64URL payload, strict UTF-8, and standard Base64 signature; reject non-canonical encodings.
3. Preserve the exact decoded JCS JSON as raw claims.
4. Strictly parse schema v2 and all seventeen activation-binding fields; retain schema v1 support for existing H2 cache compatibility.
5. Canonicalize with the existing RFC 8785 JCS implementation and require byte equality with the decoded payload.
6. Resolve `signing_key_id` against the pinned public-key registry and verify the DER signature using the exact JCS bytes.
7. Only after cryptographic verification, bind every response field to the locally persisted pending QR Request and current tenant/device state.
8. Verify expiry, replay/idempotency, customer model, sequence, license version, and entitlement semantics.
9. Persist `central_business_id`, registration status, and license cache atomically. Any failure leaves the previous valid license and business identity unchanged.
10. No online dependency is introduced; the verified signed license remains usable under the existing H2 offline-validity rules.

## 7. Required cross-app golden vectors and negative tests

Both repositories MUST share identical golden test vectors for:

- one valid STANDARD_SUBSCRIPTION response;
- one valid PERFUME_PARTNER_CREDIT response;
- one valid 14-day Premium demo response;
- exact canonical JCS payload bytes and SHA-256 digest;
- exact wire string and decoded DER signature;
- wrong prefix/version, missing/extra envelope segment, empty segment, extra delimiter;
- invalid/non-canonical Base64URL payload and invalid/non-canonical standard Base64 signature;
- malformed UTF-8, BOM, malformed JSON, duplicate keys, non-canonical JSON, trailing content;
- unknown/missing top-level or activation-binding fields and wrong JSON types;
- wrong product, tenant, central business, device, fingerprint, request, challenge, or request type;
- expired/future request time, response at expiry boundary, request TTL above 600,000 ms;
- wrong key ID, unsupported algorithm, malformed DER, tampered claims/signature;
- sequence not greater than current sequence, license-version rollback, duplicate response, replay, and payload mutation under reused IDs;
- claims/wire payload exactly at and one byte above each size limit.

Cross-app tests MUST prove Admin output is accepted by Laundry and any one-byte mutation is rejected. Unit tests alone do not replace physical QR scanning on Android devices.

## 8. Milestone boundaries

- M7-04: Admin App issuer/adapter implements this contract; QR Response issuance remains disabled until issuer tests pass.
- M7-05A: Laundry envelope decoder/parser only; preserve raw claims. No signature verification, binding, replay mutation, or persistence in this sub-milestone.
- M7-05B: strict schema v2 claims parsing and binding to pending request/tenant/device.
- M7-05C: pinned-key signature verification and atomic license/central-business persistence.
- M7-05D: replay, expiry, tampering, sequence, regression, and cross-app golden-vector tests.

This document is normative for Laundry QR Response v1. Any wire or claims change requires a new protocol/schema version and synchronized updates in both repositories.