package com.ravi.fit.data.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.KeyPermanentlyInvalidatedException
import com.ravi.fit.BuildConfig
import com.ravi.fit.domain.coach.ApiKeySource
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import java.io.File
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Contract for reading, saving, and clearing the Cloud Gemini API key without ever exposing raw
 * secret strings in UI state, logs, or version-controlled files.
 *
 * @property statusFlow Reactive [ApiKeyVaultStatus] describing whether a key is configured.
 */
interface ApiKeyVault {
    /** Reactive non-sensitive snapshot of API key availability and masked suffix. */
    val statusFlow: StateFlow<ApiKeyVaultStatus>

    /**
     * Resolves the active trimmed Gemini API key for outbound HTTPS calls, or `null` when unconfigured.
     */
    fun resolveActiveApiKey(): String?

    /**
     * Encrypts and stores [rawApiKey] on the device (ignoring blank strings safely).
     *
     * @param rawApiKey Raw Gemini API key pasted by the user in Settings.
     */
    fun saveUserApiKey(rawApiKey: String)

    /**
     * Deletes any user-saved on-device encrypted key, reverting to `local.properties` if present.
     */
    fun clearUserApiKey()
}

/**
 * Hardware-backed `AndroidKeyStore` (`AES/GCM/NoPadding`) implementation of [ApiKeyVault] that
 * persists ciphertext strictly inside [Context.getNoBackupFilesDir] so keys are excluded from
 * Android Auto Backup, ADB cloud backups, and Git.
 *
 * @param context Android [Context] providing `noBackupFilesDir`.
 * @property defaultBuildConfigKey Optional developer key injected at build time from gitignored `local.properties`.
 */
class SecureApiKeyStore internal constructor(
    context: Context,
    private val defaultBuildConfigKey: String = BuildConfig.DEFAULT_GEMINI_API_KEY,
    private val encryptBlob: (String) -> Pair<ByteArray, ByteArray>,
    private val decryptBlob: (ByteArray, ByteArray) -> String?,
) : ApiKeyVault {
    constructor(
        context: Context,
        defaultBuildConfigKey: String = BuildConfig.DEFAULT_GEMINI_API_KEY,
    ) : this(
        context = context,
        defaultBuildConfigKey = defaultBuildConfigKey,
        encryptBlob = ::encryptWithAndroidKeyStore,
        decryptBlob = ::decryptWithAndroidKeyStore,
    )

    private val appContext: Context = context.applicationContext ?: context
    private val encryptedKeyFile: File = File(appContext.noBackupFilesDir, ENCRYPTED_FILE_NAME)
    private val _statusFlow: MutableStateFlow<ApiKeyVaultStatus> = MutableStateFlow(ApiKeyVaultStatus())

    /** Reactive non-sensitive snapshot of API key availability and masked suffix. */
    override val statusFlow: StateFlow<ApiKeyVaultStatus> = _statusFlow.asStateFlow()

    init {
        _statusFlow.value = computeCurrentStatus()
    }

    /**
     * Returns the decrypted on-device user key when present, otherwise falls back to
     * [defaultBuildConfigKey] when non-blank, or `null` if neither is configured.
     */
    @Synchronized
    override fun resolveActiveApiKey(): String? {
        val storedKey = decryptEncryptedKeyFile(refreshStatusOnDelete = true)
        if (!storedKey.isNullOrBlank()) {
            return storedKey
        }
        return defaultBuildConfigKey.trim().takeIf { key -> key.isNotEmpty() }
    }

    /**
     * Encrypts [rawApiKey] with a 256-bit `AndroidKeyStore` AES-GCM key and writes the IV + ciphertext
     * atomically into `noBackupFilesDir`.
     *
     * @param rawApiKey Raw Gemini API key pasted by the user in Settings.
     */
    @Synchronized
    override fun saveUserApiKey(rawApiKey: String) {
        val sanitizedKey = rawApiKey.trim()
        if (sanitizedKey.isEmpty()) {
            return
        }
        val (ivBytes, cipherBytes) = encryptBlob(sanitizedKey)
        writeIvAndCiphertextAtomically(ivBytes = ivBytes, cipherBytes = cipherBytes)
        _statusFlow.value = computeCurrentStatus()
    }

    /**
     * Deletes the encrypted key file in `noBackupFilesDir` and refreshes [statusFlow].
     */
    @Synchronized
    override fun clearUserApiKey() {
        if (encryptedKeyFile.exists()) {
            encryptedKeyFile.delete()
        }
        _statusFlow.value = computeCurrentStatus()
    }

    /**
     * Evaluates the current [ApiKeyVaultStatus] without exposing the underlying key string.
     */
    private fun computeCurrentStatus(): ApiKeyVaultStatus {
        val onDeviceKey = decryptEncryptedKeyFile(refreshStatusOnDelete = false)
        if (!onDeviceKey.isNullOrBlank()) {
            return ApiKeyVaultStatus(
                source = ApiKeySource.ENCRYPTED_ON_DEVICE,
                maskedTail = maskApiKeyTail(onDeviceKey),
            )
        }
        val fallbackKey = defaultBuildConfigKey.trim()
        if (fallbackKey.isNotEmpty()) {
            return ApiKeyVaultStatus(
                source = ApiKeySource.LOCAL_BUILD_CONFIG,
                maskedTail = maskApiKeyTail(fallbackKey),
            )
        }
        return ApiKeyVaultStatus(source = ApiKeySource.NOT_CONFIGURED, maskedTail = "")
    }

    /**
     * Reads and decrypts the user key from [encryptedKeyFile], deleting the blob ONLY on
     * unrecoverable crypto/keystore corruption and preserving it across transient I/O errors.
     *
     * @param refreshStatusOnDelete When `true`, updates [_statusFlow] after deleting a corrupt file.
     */
    private fun decryptEncryptedKeyFile(refreshStatusOnDelete: Boolean): String? {
        if (!encryptedKeyFile.isFile) return null
        return try {
            val payload = encryptedKeyFile.readBytes()
            decryptPayload(payload)
        } catch (error: Exception) {
            if (isUnrecoverableCryptoError(error)) {
                if (encryptedKeyFile.exists()) {
                    encryptedKeyFile.delete()
                }
                if (refreshStatusOnDelete) {
                    _statusFlow.value = computeCurrentStatus()
                }
            }
            null
        }
    }

    /**
     * Unpacks `[ivLength][iv][ciphertext]` from [payload] and delegates decryption to [decryptBlob].
     *
     * @param payload Raw byte array read from [encryptedKeyFile].
     */
    private fun decryptPayload(payload: ByteArray): String? {
        if (payload.size <= MIN_PAYLOAD_HEADER_BYTES) return null
        val ivLength = payload[0].toInt() and UNSIGNED_BYTE_MASK
        val cipherOffset = IV_LENGTH_PREFIX_BYTES + ivLength
        if (ivLength <= 0 || payload.size <= cipherOffset) return null
        val ivBytes = payload.copyOfRange(IV_LENGTH_PREFIX_BYTES, cipherOffset)
        val cipherBytes = payload.copyOfRange(cipherOffset, payload.size)
        return decryptBlob(ivBytes, cipherBytes)
            ?.trim()
            ?.takeIf { text -> text.isNotEmpty() }
    }

    /**
     * Writes `[ivLength][ivBytes][cipherBytes]` atomically via a staging `.tmp` file before
     * renaming to [encryptedKeyFile] so partial writes never corrupt stored credentials.
     *
     * @param ivBytes Random initialization vector generated by `AndroidKeyStore`.
     * @param cipherBytes Encrypted key bytes including the 128-bit GCM authentication tag.
     */
    private fun writeIvAndCiphertextAtomically(
        ivBytes: ByteArray,
        cipherBytes: ByteArray,
    ) {
        val parentDir = encryptedKeyFile.parentFile
        parentDir?.mkdirs()
        val cipherOffset = IV_LENGTH_PREFIX_BYTES + ivBytes.size
        val output = ByteArray(cipherOffset + cipherBytes.size)
        output[0] = ivBytes.size.toByte()
        System.arraycopy(ivBytes, 0, output, IV_LENGTH_PREFIX_BYTES, ivBytes.size)
        System.arraycopy(cipherBytes, 0, output, cipherOffset, cipherBytes.size)

        val tempFile = File(parentDir, "$ENCRYPTED_FILE_NAME.tmp")
        tempFile.writeBytes(output)
        if (tempFile.renameTo(encryptedKeyFile)) return
        if (encryptedKeyFile.exists()) {
            encryptedKeyFile.delete()
        }
        if (tempFile.renameTo(encryptedKeyFile)) return
        tempFile.copyTo(encryptedKeyFile, overwrite = true)
        tempFile.delete()
    }

    /**
     * Masks an API key down to `"••••"` plus at most its final 4 characters so raw keys never surface in UI.
     */
    companion object {
        private const val ANDROID_KEYSTORE_PROVIDER: String = "AndroidKeyStore"
        private const val KEYSTORE_ALIAS: String = "com.ravi.fit.gemini_coach_aes_v1"
        private const val ENCRYPTED_FILE_NAME: String = "fit_gemini_api_key.enc"
        private const val AES_GCM_TRANSFORMATION: String = "AES/GCM/NoPadding"
        private const val AES_KEY_SIZE_BITS: Int = 256
        private const val GCM_AUTH_TAG_BITS: Int = 128
        private const val IV_LENGTH_PREFIX_BYTES: Int = 1
        private const val MIN_PAYLOAD_HEADER_BYTES: Int = 16
        private const val UNSIGNED_BYTE_MASK: Int = 0xFF
        private const val MIN_LENGTH_FOR_SUFFIX_MASK: Int = 8
        private const val VISIBLE_SUFFIX_CHARS: Int = 4
        private const val MASK_PREFIX: String = "••••"

        /**
         * Returns `true` only when [error] represents unrecoverable `AndroidKeyStore` or GCM
         * authentication corruption rather than a transient filesystem I/O failure.
         *
         * @param error Exception caught while reading or decrypting the key blob.
         */
        internal fun isUnrecoverableCryptoError(error: Throwable): Boolean = when (error) {
            is AEADBadTagException,
            is KeyPermanentlyInvalidatedException,
            is UnrecoverableKeyException,
            is InvalidKeyException,
            -> true
            else -> false
        }

        private fun encryptWithAndroidKeyStore(sanitizedKey: String): Pair<ByteArray, ByteArray> {
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            return cipher.iv to cipher.doFinal(sanitizedKey.encodeToByteArray())
        }

        private fun decryptWithAndroidKeyStore(
            ivBytes: ByteArray,
            cipherBytes: ByteArray,
        ): String? {
            val key = loadExistingSecretKey() ?: return null
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_AUTH_TAG_BITS, ivBytes))
            return cipher.doFinal(cipherBytes).decodeToString()
        }

        private fun loadExistingSecretKey(): SecretKey? {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply { load(null) }
            val entry = keyStore.getEntry(KEYSTORE_ALIAS, null) as? KeyStore.SecretKeyEntry
            return entry?.secretKey
        }

        private fun getOrCreateSecretKey(): SecretKey {
            loadExistingSecretKey()?.let { existing -> return existing }
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(AES_KEY_SIZE_BITS)
                .build()
            generator.init(spec)
            return generator.generateKey()
        }

        /**
         * Produces a redacted suffix preview (`"••••ABCD"`) for keys of length `>= 8`, or `"••••"` for shorter keys.
         *
         * @param rawKey Non-empty trimmed key string to mask.
         */
        fun maskApiKeyTail(rawKey: String): String {
            val trimmed = rawKey.trim()
            if (trimmed.isEmpty()) return ""
            if (trimmed.length < MIN_LENGTH_FOR_SUFFIX_MASK) return MASK_PREFIX
            return MASK_PREFIX + trimmed.takeLast(VISIBLE_SUFFIX_CHARS)
        }
    }
}
