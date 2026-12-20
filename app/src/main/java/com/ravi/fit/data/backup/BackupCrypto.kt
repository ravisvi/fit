package com.ravi.fit.data.backup

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Typed failure categories emitted by [BackupCrypto] during key derivation, encryption, or decryption.
 */
enum class BackupCryptoErrorReason {
    /** Supplied passphrase was empty or whitespace-only. */
    BLANK_PASSPHRASE,

    /** Outer envelope specified a KDF algorithm other than [BackupCrypto.KDF_ALGORITHM]. */
    UNSUPPORTED_KDF,

    /** Outer envelope specified an iteration count outside allowed safety bounds. */
    INVALID_KDF_ITERATIONS,

    /** Salt byte array did not match [BackupCrypto.SALT_LENGTH_BYTES]. */
    INVALID_SALT_LENGTH,

    /** GCM initialization vector did not match [BackupCrypto.IV_LENGTH_BYTES]. */
    INVALID_IV_LENGTH,

    /** Passphrase was incorrect or ciphertext/tag/IV/salt was tampered with. */
    AUTHENTICATION_OR_DECRYPT_FAILED,

    /** Underlying JCE crypto provider failed unexpectedly. */
    CRYPTO_OPERATION_FAILED,
}

/**
 * Typed exception raised by [BackupCrypto] without ever leaking passphrase material.
 *
 * @property reason Categorized cryptographic failure reason.
 * @param message Human-readable diagnostic summary safe for display and logs.
 * @param cause Optional underlying cryptographic cause.
 */
class BackupCryptoException(
    val reason: BackupCryptoErrorReason,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Raw encrypted backup payload produced by [BackupCrypto.encrypt] and consumed by [BackupCrypto.decrypt].
 *
 * @property kdf Key derivation algorithm identifier (always [BackupCrypto.KDF_ALGORITHM]).
 * @property kdfIterations PBKDF2 iteration count used to derive the AES key.
 * @property salt Unique random salt bytes (length [BackupCrypto.SALT_LENGTH_BYTES]).
 * @property iv Unique random AES-GCM initialization vector (length [BackupCrypto.IV_LENGTH_BYTES]).
 * @property ciphertext Authenticated AES-GCM ciphertext including the 128-bit authentication tag.
 */
data class EncryptedBackupPayload(
    val kdf: String,
    val kdfIterations: Int,
    val salt: ByteArray,
    val iv: ByteArray,
    val ciphertext: ByteArray,
) {
    /**
     * Compares encrypted payloads by value across both metadata and byte arrays.
     *
     * @param other Candidate object for equality comparison.
     */
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EncryptedBackupPayload) return false
        return kdf == other.kdf &&
            kdfIterations == other.kdfIterations &&
            salt.contentEquals(other.salt) &&
            iv.contentEquals(other.iv) &&
            ciphertext.contentEquals(other.ciphertext)
    }

    /**
     * Computes a stable content-based hash code across metadata and byte arrays.
     */
    override fun hashCode(): Int {
        var result = kdf.hashCode()
        result = 31 * result + kdfIterations
        result = 31 * result + salt.contentHashCode()
        result = 31 * result + iv.contentHashCode()
        result = 31 * result + ciphertext.contentHashCode()
        return result
    }
}

/**
 * Zero-knowledge passphrase-based authenticated encryption helper for `.sfbackup` archives.
 *
 * Uses `PBKDF2WithHmacSHA256` to derive a 256-bit key and `AES/GCM/NoPadding` with a fresh
 * 16-byte salt, 12-byte IV, and 128-bit authentication tag per export. Never stores or logs
 * the caller's passphrase.
 */
object BackupCrypto {
    /** Standard PBKDF2 key derivation algorithm identifier. */
    const val KDF_ALGORITHM: String = "PBKDF2WithHmacSHA256"

    /** Authenticated symmetric cipher transformation used for backup payloads. */
    const val CIPHER_TRANSFORMATION: String = "AES/GCM/NoPadding"

    /** Symmetric key algorithm name passed to [SecretKeySpec]. */
    const val KEY_ALGORITHM: String = "AES"

    /** Default PBKDF2 iteration count balancing brute-force resistance with mobile latency. */
    const val DEFAULT_KDF_ITERATIONS: Int = 120_000

    /** Minimum accepted PBKDF2 iteration count when validating an envelope. */
    const val MIN_KDF_ITERATIONS: Int = 10_000

    /** Maximum accepted PBKDF2 iteration count to prevent CPU exhaustion on malicious files. */
    const val MAX_KDF_ITERATIONS: Int = 2_000_000

    /** Derived AES key size in bits. */
    const val KEY_LENGTH_BITS: Int = 256

    /** Random salt length in bytes. */
    const val SALT_LENGTH_BYTES: Int = 16

    /** Random AES-GCM IV length in bytes. */
    const val IV_LENGTH_BYTES: Int = 12

    /** AES-GCM authentication tag length in bits. */
    const val GCM_TAG_LENGTH_BITS: Int = 128

    /**
     * Encrypts [plaintext] using a key derived from [passphrase] with a fresh random salt and IV.
     *
     * @param plaintext UTF-8 serialized backup payload bytes.
     * @param passphrase Non-blank user-chosen passphrase (never stored or logged).
     * @param kdfIterations PBKDF2 iteration count (defaults to [DEFAULT_KDF_ITERATIONS]).
     * @param secureRandom Cryptographically strong random generator for salt and IV generation.
     * @return [EncryptedBackupPayload] containing KDF parameters, salt, IV, and ciphertext+tag.
     * @throws BackupCryptoException When the passphrase is blank or parameters are invalid.
     */
    fun encrypt(
        plaintext: ByteArray,
        passphrase: String,
        kdfIterations: Int = DEFAULT_KDF_ITERATIONS,
        secureRandom: SecureRandom = SecureRandom(),
    ): EncryptedBackupPayload {
        requireNonBlankPassphrase(passphrase)
        requireValidIterations(kdfIterations)

        val salt = ByteArray(SALT_LENGTH_BYTES).also(secureRandom::nextBytes)
        val iv = ByteArray(IV_LENGTH_BYTES).also(secureRandom::nextBytes)
        val keyBytes = deriveKeyBytes(passphrase, salt, kdfIterations)
        try {
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(keyBytes, KEY_ALGORITHM),
                GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv),
            )
            val ciphertext = cipher.doFinal(plaintext)
            return EncryptedBackupPayload(
                kdf = KDF_ALGORITHM,
                kdfIterations = kdfIterations,
                salt = salt,
                iv = iv,
                ciphertext = ciphertext,
            )
        } catch (exception: GeneralSecurityException) {
            throw BackupCryptoException(
                reason = BackupCryptoErrorReason.CRYPTO_OPERATION_FAILED,
                message = "Unable to encrypt backup payload.",
                cause = exception,
            )
        } finally {
            keyBytes.fill(0)
        }
    }

    /**
     * Decrypts and authenticates [payload] using a key derived from [passphrase].
     *
     * @param payload Encrypted envelope fields parsed from a `.sfbackup` archive.
     * @param passphrase Non-blank passphrase originally used to encrypt the backup.
     * @return Verified plaintext bytes of the decrypted payload.
     * @throws BackupCryptoException On blank passphrase, invalid parameters, wrong passphrase, or tampering.
     */
    fun decrypt(
        payload: EncryptedBackupPayload,
        passphrase: String,
    ): ByteArray {
        requireNonBlankPassphrase(passphrase)
        validateEncryptedPayload(payload)

        val keyBytes = deriveKeyBytes(passphrase, payload.salt, payload.kdfIterations)
        try {
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(keyBytes, KEY_ALGORITHM),
                GCMParameterSpec(GCM_TAG_LENGTH_BITS, payload.iv),
            )
            return cipher.doFinal(payload.ciphertext)
        } catch (exception: AEADBadTagException) {
            throw BackupCryptoException(
                reason = BackupCryptoErrorReason.AUTHENTICATION_OR_DECRYPT_FAILED,
                message = "Incorrect passphrase or corrupted backup file.",
                cause = exception,
            )
        } catch (exception: GeneralSecurityException) {
            throw BackupCryptoException(
                reason = BackupCryptoErrorReason.CRYPTO_OPERATION_FAILED,
                message = "Unable to decrypt backup payload.",
                cause = exception,
            )
        } finally {
            keyBytes.fill(0)
        }
    }

    /**
     * Ensures [passphrase] is non-blank before running key derivation.
     *
     * @param passphrase Candidate passphrase string.
     */
    private fun requireNonBlankPassphrase(passphrase: String) {
        if (passphrase.isBlank()) {
            throw BackupCryptoException(
                reason = BackupCryptoErrorReason.BLANK_PASSPHRASE,
                message = "Backup passphrase must not be blank.",
            )
        }
    }

    /**
     * Ensures [kdfIterations] falls within safe minimum and maximum bounds.
     *
     * @param kdfIterations PBKDF2 iteration count to validate.
     */
    private fun requireValidIterations(kdfIterations: Int) {
        if (kdfIterations !in MIN_KDF_ITERATIONS..MAX_KDF_ITERATIONS) {
            throw BackupCryptoException(
                reason = BackupCryptoErrorReason.INVALID_KDF_ITERATIONS,
                message = "Unsupported KDF iteration count: $kdfIterations.",
            )
        }
    }

    /**
     * Validates KDF algorithm, iteration bounds, salt length, and IV length on [payload].
     *
     * @param payload Encrypted payload metadata to validate.
     */
    private fun validateEncryptedPayload(payload: EncryptedBackupPayload) {
        if (payload.kdf != KDF_ALGORITHM) {
            throw BackupCryptoException(
                reason = BackupCryptoErrorReason.UNSUPPORTED_KDF,
                message = "Unsupported backup KDF algorithm.",
            )
        }
        requireValidIterations(payload.kdfIterations)
        if (payload.salt.size != SALT_LENGTH_BYTES) {
            throw BackupCryptoException(
                reason = BackupCryptoErrorReason.INVALID_SALT_LENGTH,
                message = "Invalid backup salt length.",
            )
        }
        if (payload.iv.size != IV_LENGTH_BYTES) {
            throw BackupCryptoException(
                reason = BackupCryptoErrorReason.INVALID_IV_LENGTH,
                message = "Invalid backup IV length.",
            )
        }
    }

    /**
     * Derives a raw 256-bit AES key from [passphrase], [salt], and [iterations], zeroing the
     * temporary passphrase character buffer immediately after derivation.
     *
     * @param passphrase User-supplied passphrase.
     * @param salt Random salt bytes.
     * @param iterations PBKDF2 iteration count.
     * @return Freshly allocated 32-byte key array that callers must zero in a `finally` block.
     */
    private fun deriveKeyBytes(
        passphrase: String,
        salt: ByteArray,
        iterations: Int,
    ): ByteArray {
        val passphraseChars = passphrase.toCharArray()
        val keySpec = PBEKeySpec(passphraseChars, salt, iterations, KEY_LENGTH_BITS)
        try {
            val factory = SecretKeyFactory.getInstance(KDF_ALGORITHM)
            return factory.generateSecret(keySpec).encoded
        } catch (exception: GeneralSecurityException) {
            throw BackupCryptoException(
                reason = BackupCryptoErrorReason.CRYPTO_OPERATION_FAILED,
                message = "Unable to derive encryption key.",
                cause = exception,
            )
        } finally {
            keySpec.clearPassword()
            passphraseChars.fill('\u0000')
        }
    }
}
