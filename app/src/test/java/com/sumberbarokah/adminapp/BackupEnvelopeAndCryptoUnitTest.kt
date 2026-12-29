package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.core.backup.BackupCrypto
import com.sumberbarokah.adminapp.core.backup.BackupEnvelope
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Pengujian unit kriptografi & parser binary envelope SBADM-BKP (TC-14A).
 */
class BackupEnvelopeAndCryptoUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val crypto = BackupCrypto()

    @Test
    fun `argon2id uses exact fixed parameters 19 MiB 2 iterations 1 parallelism 32 byte output`() {
        val password = "StrongBackupPassword#2026".toCharArray()
        val salt = ByteArray(16) { (it + 1).toByte() }
        val derived = crypto.deriveArgon2idKey(password, salt)

        val expected = ByteArray(32)
        val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withMemoryAsKB(19 * 1024)
            .withIterations(2)
            .withParallelism(1)
            .withSalt(salt)
            .build()
        Argon2BytesGenerator().apply {
            init(params)
            generateBytes("StrongBackupPassword#2026".toByteArray(StandardCharsets.UTF_8), expected, 0, expected.size)
        }

        assertEquals(32, derived.size)
        assertArrayEquals(expected, derived)
    }

    @Test
    fun `encrypt and decrypt round-trip succeeds and uses unique nonce and salt per encryption`() {
        val plaintextFile = tempFolder.newFile("plain.bin")
        val payloadBytes = "SQLite backup test payload 1234567890".repeat(25).toByteArray()
        plaintextFile.writeBytes(payloadBytes)

        val password1 = "KunciRahasia#2026".toCharArray()
        val out1 = ByteArrayOutputStream()
        val enc1 = crypto.encryptFile(
            plaintextFile = plaintextFile,
            destinationStream = out1,
            password = password1,
            backupId = "bkp-001",
            createdAtEpochMs = 1_750_000_000_000L,
            schemaVersion = 1,
            appVersion = "0.1.0",
        ) as DomainResult.Success

        val password2 = "KunciRahasia#2026".toCharArray()
        val out2 = ByteArrayOutputStream()
        val enc2 = crypto.encryptFile(
            plaintextFile = plaintextFile,
            destinationStream = out2,
            password = password2,
            backupId = "bkp-002",
            createdAtEpochMs = 1_750_000_000_100L,
            schemaVersion = 1,
            appVersion = "0.1.0",
        ) as DomainResult.Success

        assertFalse(enc1.value.header.nonce.contentEquals(enc2.value.header.nonce))
        assertFalse(enc1.value.header.salt.contentEquals(enc2.value.header.salt))
        assertEquals(16, enc1.value.header.salt.size)
        assertEquals(12, enc1.value.header.nonce.size)
        assertEquals(16, enc1.value.header.tagLength)

        val decryptedFile = File(tempFolder.root, "decrypted.bin")
        val decRes = crypto.decryptAndVerifyStream(
            sourceStream = ByteArrayInputStream(out1.toByteArray()),
            knownFileSize = out1.size().toLong(),
            password = "KunciRahasia#2026".toCharArray(),
            destinationPlaintextFile = decryptedFile,
        )
        assertTrue(decRes is DomainResult.Success)
        assertArrayEquals(payloadBytes, decryptedFile.readBytes())
    }

    @Test
    fun `wrong password and 1-bit flip in header ciphertext or tag are rejected and clean temp file`() {
        val plaintextFile = tempFolder.newFile("plain2.bin")
        plaintextFile.writeBytes("Confidential SQLite snapshot".toByteArray())
        val encryptedOut = ByteArrayOutputStream()
        val enc = crypto.encryptFile(
            plaintextFile = plaintextFile,
            destinationStream = encryptedOut,
            password = "PassBenar#2026".toCharArray(),
            backupId = "bkp-bitflip",
            createdAtEpochMs = 1_750_000_000_000L,
            schemaVersion = 1,
            appVersion = "0.1.0",
        ) as DomainResult.Success
        val validBytes = encryptedOut.toByteArray()

        // 1. Wrong password
        val outWrongPw = File(tempFolder.root, "wrong_pw.bin")
        val wrongPwRes = crypto.decryptAndVerifyStream(
            sourceStream = ByteArrayInputStream(validBytes),
            knownFileSize = validBytes.size.toLong(),
            password = "PassSalah#2026".toCharArray(),
            destinationPlaintextFile = outWrongPw,
        )
        assertEquals(DomainErrorCode.BACKUP_INVALID, wrongPwRes.errorOrNull()?.code)
        assertFalse(outWrongPw.exists())

        // 2. 1-bit flip in header (createdAt byte inside authenticated AAD)
        val flippedHeader = validBytes.copyOf()
        flippedHeader[65] = (flippedHeader[65].toInt() xor 0x01).toByte()
        val outFlipHeader = File(tempFolder.root, "flip_header.bin")
        val flipHeaderRes = crypto.decryptAndVerifyStream(
            sourceStream = ByteArrayInputStream(flippedHeader),
            knownFileSize = flippedHeader.size.toLong(),
            password = "PassBenar#2026".toCharArray(),
            destinationPlaintextFile = outFlipHeader,
        )
        assertEquals(DomainErrorCode.BACKUP_INVALID, flipHeaderRes.errorOrNull()?.code)
        assertFalse(outFlipHeader.exists())

        // 3. 1-bit flip in ciphertext
        val headerLen = enc.value.header.headerLength
        val flippedCipher = validBytes.copyOf()
        flippedCipher[headerLen + 3] = (flippedCipher[headerLen + 3].toInt() xor 0x01).toByte()
        val outFlipCipher = File(tempFolder.root, "flip_cipher.bin")
        val flipCipherRes = crypto.decryptAndVerifyStream(
            sourceStream = ByteArrayInputStream(flippedCipher),
            knownFileSize = flippedCipher.size.toLong(),
            password = "PassBenar#2026".toCharArray(),
            destinationPlaintextFile = outFlipCipher,
        )
        assertEquals(DomainErrorCode.BACKUP_INVALID, flipCipherRes.errorOrNull()?.code)
        assertFalse(outFlipCipher.exists())

        // 4. 1-bit flip in GCM tag (last byte)
        val flippedTag = validBytes.copyOf()
        flippedTag[flippedTag.lastIndex] = (flippedTag[flippedTag.lastIndex].toInt() xor 0x01).toByte()
        val outFlipTag = File(tempFolder.root, "flip_tag.bin")
        val flipTagRes = crypto.decryptAndVerifyStream(
            sourceStream = ByteArrayInputStream(flippedTag),
            knownFileSize = flippedTag.size.toLong(),
            password = "PassBenar#2026".toCharArray(),
            destinationPlaintextFile = outFlipTag,
        )
        assertEquals(DomainErrorCode.BACKUP_INVALID, flipTagRes.errorOrNull()?.code)
        assertFalse(outFlipTag.exists())
    }

    @Test
    fun `strict envelope parser rejects oversized file oversized header unknown fields params overflow truncation and trailing bytes`() {
        val validBytes = createEncryptedSample()

        // File > 512 MiB rejected before reading stream
        val oversizeFileRes = BackupEnvelope.readAndValidateHeader(
            input = ByteArrayInputStream(ByteArray(0)),
            knownFileSize = BackupEnvelope.MAX_FILE_BYTES + 1L,
        )
        assertEquals(DomainErrorCode.BACKUP_INVALID, oversizeFileRes.errorOrNull()?.code)

        // Unknown magic
        val badMagic = validBytes.copyOf()
        badMagic[0] = 'X'.code.toByte()
        assertEquals(
            DomainErrorCode.BACKUP_INVALID,
            BackupEnvelope.readAndValidateHeader(ByteArrayInputStream(badMagic)).errorOrNull()?.code,
        )

        // Unknown format version -> BACKUP_INCOMPATIBLE
        val badVersion = validBytes.copyOf()
        ByteBuffer.wrap(badVersion).order(ByteOrder.BIG_ENDIAN).putShort(9, 2.toShort())
        assertEquals(
            DomainErrorCode.BACKUP_INCOMPATIBLE,
            BackupEnvelope.readAndValidateHeader(ByteArrayInputStream(badVersion)).errorOrNull()?.code,
        )

        // Header > 4 KiB
        val badHeaderLen = validBytes.copyOf()
        ByteBuffer.wrap(badHeaderLen).order(ByteOrder.BIG_ENDIAN).putInt(11, BackupEnvelope.MAX_HEADER_BYTES + 1)
        assertEquals(
            DomainErrorCode.BACKUP_INVALID,
            BackupEnvelope.readAndValidateHeader(ByteArrayInputStream(badHeaderLen)).errorOrNull()?.code,
        )

        // Unknown cipher ID
        val badCipher = validBytes.copyOf()
        badCipher[15] = 9
        assertEquals(
            DomainErrorCode.BACKUP_INVALID,
            BackupEnvelope.readAndValidateHeader(ByteArrayInputStream(badCipher)).errorOrNull()?.code,
        )

        // Unknown KDF ID
        val badKdf = validBytes.copyOf()
        badKdf[16] = 9
        assertEquals(
            DomainErrorCode.BACKUP_INVALID,
            BackupEnvelope.readAndValidateHeader(ByteArrayInputStream(badKdf)).errorOrNull()?.code,
        )

        // Different Argon2id memory parameter (downgrade rejected)
        val downgradedMem = validBytes.copyOf()
        ByteBuffer.wrap(downgradedMem).order(ByteOrder.BIG_ENDIAN).putInt(18, 4 * 1024)
        assertEquals(
            DomainErrorCode.BACKUP_INVALID,
            BackupEnvelope.readAndValidateHeader(ByteArrayInputStream(downgradedMem)).errorOrNull()?.code,
        )

        // Different Argon2id iterations
        val downgradedIter = validBytes.copyOf()
        ByteBuffer.wrap(downgradedIter).order(ByteOrder.BIG_ENDIAN).putInt(22, 1)
        assertEquals(
            DomainErrorCode.BACKUP_INVALID,
            BackupEnvelope.readAndValidateHeader(ByteArrayInputStream(downgradedIter)).errorOrNull()?.code,
        )

        // Integer overflow in ciphertextLength
        val overflowCipherLen = validBytes.copyOf()
        ByteBuffer.wrap(overflowCipherLen).order(ByteOrder.BIG_ENDIAN).putLong(75, Long.MAX_VALUE)
        assertEquals(
            DomainErrorCode.BACKUP_INVALID,
            BackupEnvelope.readAndValidateHeader(ByteArrayInputStream(overflowCipherLen)).errorOrNull()?.code,
        )

        // Truncated file
        val truncated = validBytes.copyOf(validBytes.size - 5)
        val decTruncated = File(tempFolder.root, "trunc.bin")
        assertEquals(
            DomainErrorCode.BACKUP_INVALID,
            crypto.decryptAndVerifyStream(
                sourceStream = ByteArrayInputStream(truncated),
                knownFileSize = null,
                password = "SamplePassword#2026".toCharArray(),
                destinationPlaintextFile = decTruncated,
            ).errorOrNull()?.code,
        )
        assertFalse(decTruncated.exists())

        // Trailing bytes appended
        val trailing = validBytes + byteArrayOf(0x01, 0x02)
        val decTrailing = File(tempFolder.root, "trailing.bin")
        assertEquals(
            DomainErrorCode.BACKUP_INVALID,
            crypto.decryptAndVerifyStream(
                sourceStream = ByteArrayInputStream(trailing),
                knownFileSize = null,
                password = "SamplePassword#2026".toCharArray(),
                destinationPlaintextFile = decTrailing,
            ).errorOrNull()?.code,
        )
        assertFalse(decTrailing.exists())
    }

    @Test
    fun `duplicate TLV field in header is rejected before decryption`() {
        val salt = ByteArray(16) { 0x11 }
        val nonce = ByteArray(12) { 0x22 }
        val validHeader = (BackupEnvelope.encodeHeader(
            backupId = "bkp-dup",
            createdAtEpochMs = 1_750_000_000_000L,
            schemaVersion = 1,
            appVersion = "0.1.0",
            salt = salt,
            nonce = nonce,
            ciphertextLength = 32L,
        ) as DomainResult.Success).value

        // Craft header with 2 identical TAG_BACKUP_ID TLV entries
        val idBytes = "bkp-dup".toByteArray(StandardCharsets.UTF_8)
        val craftedLen = BackupEnvelope.FIXED_HEADER_END_OFFSET + (4 + idBytes.size) * 2
        val buf = ByteBuffer.allocate(craftedLen).order(ByteOrder.BIG_ENDIAN)
        buf.put(validHeader.rawHeaderBytes, 0, BackupEnvelope.FIXED_HEADER_END_OFFSET)
        buf.putInt(11, craftedLen)
        buf.putShort(83, 2.toShort())
        repeat(2) {
            buf.putShort(0x0001.toShort())
            buf.putShort(idBytes.size.toShort())
            buf.put(idBytes)
        }

        val parseRes = BackupEnvelope.readAndValidateHeader(ByteArrayInputStream(buf.array()))
        assertEquals(DomainErrorCode.BACKUP_INVALID, parseRes.errorOrNull()?.code)
    }

    private fun createEncryptedSample(): ByteArray {
        val plaintextFile = tempFolder.newFile("sample_${System.nanoTime()}.bin")
        plaintextFile.writeBytes("Valid SQLite Snapshot Header".toByteArray())
        val out = ByteArrayOutputStream()
        crypto.encryptFile(
            plaintextFile = plaintextFile,
            destinationStream = out,
            password = "SamplePassword#2026".toCharArray(),
            backupId = "bkp-sample",
            createdAtEpochMs = 1_750_000_000_000L,
            schemaVersion = 1,
            appVersion = "0.1.0",
        )
        return out.toByteArray()
    }
}
