package com.ravi.fit.data.backup

import java.nio.charset.StandardCharsets
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * JVM unit tests verifying [BackupCrypto] encryption, authentication, salt/IV uniqueness,
 * and strict input validation.
 */
class BackupCryptoTest {

    /**
     * Verifies encrypting and decrypting arbitrary UTF-8 payload bytes round-trips verbatim.
     */
    @Test
    fun encryptAndDecrypt_roundTripsPlaintext() {
        val original = """{"hello":"simplyfit","emoji":"🏃‍♂️💪"}""".toByteArray(StandardCharsets.UTF_8)
        val passphrase = "correct horse battery staple"

        val encrypted = BackupCrypto.encrypt(
            plaintext = original,
            passphrase = passphrase,
            kdfIterations = BackupCrypto.MIN_KDF_ITERATIONS,
        )
        val decrypted = BackupCrypto.decrypt(payload = encrypted, passphrase = passphrase)

        assertEquals(BackupCrypto.KDF_ALGORITHM, encrypted.kdf)
        assertEquals(BackupCrypto.SALT_LENGTH_BYTES, encrypted.salt.size)
        assertEquals(BackupCrypto.IV_LENGTH_BYTES, encrypted.iv.size)
        assertArrayEquals(original, decrypted)
    }

    /**
     * Verifies repeated encryptions of identical plaintext and passphrase use distinct random salt and IV.
     */
    @Test
    fun encrypt_generatesUniqueSaltAndIvPerCall() {
        val plaintext = "same payload".toByteArray(StandardCharsets.UTF_8)
        val passphrase = "same-passphrase-123"

        val first = BackupCrypto.encrypt(
            plaintext = plaintext,
            passphrase = passphrase,
            kdfIterations = BackupCrypto.MIN_KDF_ITERATIONS,
        )
        val second = BackupCrypto.encrypt(
            plaintext = plaintext,
            passphrase = passphrase,
            kdfIterations = BackupCrypto.MIN_KDF_ITERATIONS,
        )

        assertFalse(first.salt.contentEquals(second.salt))
        assertFalse(first.iv.contentEquals(second.iv))
        assertFalse(first.ciphertext.contentEquals(second.ciphertext))
    }

    /**
     * Verifies decrypting with an incorrect passphrase throws [BackupCryptoErrorReason.AUTHENTICATION_OR_DECRYPT_FAILED].
     */
    @Test
    fun decrypt_withWrongPassphrase_throwsAuthenticationFailure() {
        val encrypted = BackupCrypto.encrypt(
            plaintext = "secret data".toByteArray(StandardCharsets.UTF_8),
            passphrase = "right-passphrase",
            kdfIterations = BackupCrypto.MIN_KDF_ITERATIONS,
        )

        val exception = assertThrows(BackupCryptoException::class.java) {
            BackupCrypto.decrypt(payload = encrypted, passphrase = "wrong-passphrase")
        }

        assertEquals(BackupCryptoErrorReason.AUTHENTICATION_OR_DECRYPT_FAILED, exception.reason)
    }

    /**
     * Verifies flipping a single bit in ciphertext fails GCM authentication cleanly.
     */
    @Test
    fun decrypt_withTamperedCiphertext_throwsAuthenticationFailure() {
        val encrypted = BackupCrypto.encrypt(
            plaintext = "integrity matters".toByteArray(StandardCharsets.UTF_8),
            passphrase = "strong-passphrase",
            kdfIterations = BackupCrypto.MIN_KDF_ITERATIONS,
        )
        val tamperedCiphertext = encrypted.ciphertext.copyOf().also { bytes ->
            bytes[0] = (bytes[0].toInt() xor 0x01).toByte()
        }
        val tampered = encrypted.copy(ciphertext = tamperedCiphertext)

        val exception = assertThrows(BackupCryptoException::class.java) {
            BackupCrypto.decrypt(payload = tampered, passphrase = "strong-passphrase")
        }

        assertEquals(BackupCryptoErrorReason.AUTHENTICATION_OR_DECRYPT_FAILED, exception.reason)
    }

    /**
     * Verifies blank or whitespace-only passphrases are rejected on both encrypt and decrypt.
     */
    @Test
    fun encryptAndDecrypt_withBlankPassphrase_throwsBlankPassphraseError() {
        val encryptError = assertThrows(BackupCryptoException::class.java) {
            BackupCrypto.encrypt(
                plaintext = "data".toByteArray(StandardCharsets.UTF_8),
                passphrase = "   ",
            )
        }
        assertEquals(BackupCryptoErrorReason.BLANK_PASSPHRASE, encryptError.reason)

        val validEncrypted = BackupCrypto.encrypt(
            plaintext = "data".toByteArray(StandardCharsets.UTF_8),
            passphrase = "valid",
            kdfIterations = BackupCrypto.MIN_KDF_ITERATIONS,
        )
        val decryptError = assertThrows(BackupCryptoException::class.java) {
            BackupCrypto.decrypt(payload = validEncrypted, passphrase = "")
        }
        assertEquals(BackupCryptoErrorReason.BLANK_PASSPHRASE, decryptError.reason)
    }
}
