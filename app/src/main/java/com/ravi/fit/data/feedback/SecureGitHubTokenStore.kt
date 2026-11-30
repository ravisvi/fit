package com.ravi.fit.data.feedback

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.ravi.fit.BuildConfig
import com.ravi.fit.data.ai.SecureApiKeyStore
import com.ravi.fit.domain.coach.ApiKeySource
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Contract for reading, encrypting, saving, and clearing the fine-grained GitHub Personal Access
 * Token (PAT) used for direct in-app feedback & bug reporting without exposing raw secrets in UI
 * state, logs, or version-controlled files.
 *
 * @property statusFlow Reactive non-sensitive [ApiKeyVaultStatus] reflecting PAT readiness.
 */
interface GitHubTokenVault {
    /** Reactive non-sensitive snapshot of GitHub PAT availability and masked suffix. */
    val statusFlow: StateFlow<ApiKeyVaultStatus>

    /**
     * Resolves the active trimmed GitHub PAT for outbound REST calls, or `null` when unconfigured.
     */
    fun resolveActiveToken(): String?

    /**
     * Encrypts and stores [rawToken] on device inside `noBackupFilesDir` (ignoring blanks safely).
     *
     * @param rawToken Fine-grained GitHub PAT pasted by the user in Settings.
     */
    fun saveUserToken(rawToken: String)

    /**
     * Deletes any user-saved encrypted GitHub PAT, reverting to `local.properties` if present.
     */
    fun clearUserToken()
}

/**
 * Hardware-backed `AndroidKeyStore` (`AES/GCM/NoPadding`) implementation of [GitHubTokenVault]
 * storing ciphertext strictly inside [Context.getNoBackupFilesDir] (`android:allowBackup="false"`).
 *
 * @param context Android [Context] providing `noBackupFilesDir`.
 * @property defaultBuildConfigToken Optional developer PAT injected from gitignored `local.properties`.
 * @property encryptBlob Encryption lambda returning `(ivBytes, cipherBytes)` for unit testability.
 * @property decryptBlob Decryption lambda returning plaintext from `(ivBytes, cipherBytes)`.
 */
class SecureGitHubTokenStore internal constructor(
    context: Context,
    private val defaultBuildConfigToken: String = BuildConfig.DEFAULT_GITHUB_FEEDBACK_TOKEN,
    private val encryptBlob: (String) -> Pair<ByteArray, ByteArray>,
    private val decryptBlob: (ByteArray, ByteArray) -> String?,
) : GitHubTokenVault {

    constructor(
        context: Context,
        defaultBuildConfigToken: String = BuildConfig.DEFAULT_GITHUB_FEEDBACK_TOKEN,
    ) : this(
        context = context,
        defaultBuildConfigToken = defaultBuildConfigToken,
        encryptBlob = ::encryptWithAndroidKeyStore,
        decryptBlob = ::decryptWithAndroidKeyStore,
    )

    private val appContext: Context = context.applicationContext ?: context
    private val encryptedTokenFile: File = File(appContext.noBackupFilesDir, ENCRYPTED_FILE_NAME)
    private val _statusFlow: MutableStateFlow<ApiKeyVaultStatus> = MutableStateFlow(ApiKeyVaultStatus())

    /** Reactive non-sensitive snapshot of GitHub PAT availability and masked suffix. */
    override val statusFlow: StateFlow<ApiKeyVaultStatus> = _statusFlow.asStateFlow()

    init {
        _statusFlow.value = computeCurrentStatus()
    }

    /**
     * Returns the decrypted on-device GitHub PAT when present, falling back to
     * [defaultBuildConfigToken] or `null` when unconfigured.
     */
    @Synchronized
    override fun resolveActiveToken(): String? {
        val stored = decryptEncryptedFile(refreshStatusOnDelete = true)
        if (!stored.isNullOrBlank()) return stored
        return defaultBuildConfigToken.trim().takeIf(String::isNotEmpty)
    }

    /**
     * Encrypts [rawToken] with a 256-bit `AndroidKeyStore` AES-GCM key and writes atomically into
     * `noBackupFilesDir`.
     *
     * @param rawToken Raw GitHub Personal Access Token pasted in Settings.
     */
    @Synchronized
    override fun saveUserToken(rawToken: String) {
        val sanitized = rawToken.trim()
        if (sanitized.isEmpty()) return
        val (ivBytes, cipherBytes) = encryptBlob(sanitized)
        writeAtomically(ivBytes = ivBytes, cipherBytes = cipherBytes)
        _statusFlow.value = computeCurrentStatus()
    }

    /**
     * Deletes the encrypted GitHub PAT blob from `noBackupFilesDir` and refreshes [statusFlow].
     */
    @Synchronized
    override fun clearUserToken() {
        if (encryptedTokenFile.exists()) {
            encryptedTokenFile.delete()
        }
        _statusFlow.value = computeCurrentStatus()
    }

    /**
     * Computes the current non-sensitive [ApiKeyVaultStatus] without exposing raw token characters.
     */
    private fun computeCurrentStatus(): ApiKeyVaultStatus {
        val onDevice = decryptEncryptedFile(refreshStatusOnDelete = false)
        if (!onDevice.isNullOrBlank()) {
            return ApiKeyVaultStatus(
                source = ApiKeySource.ENCRYPTED_ON_DEVICE,
                maskedTail = SecureApiKeyStore.maskApiKeyTail(onDevice),
            )
        }
        val fallback = defaultBuildConfigToken.trim()
        if (fallback.isNotEmpty()) {
            return ApiKeyVaultStatus(
                source = ApiKeySource.LOCAL_BUILD_CONFIG,
                maskedTail = SecureApiKeyStore.maskApiKeyTail(fallback),
            )
        }
        return ApiKeyVaultStatus(source = ApiKeySource.NOT_CONFIGURED, maskedTail = "")
    }

    /**
     * Reads and decrypts [encryptedTokenFile], deleting only on unrecoverable crypto corruption.
     *
     * @param refreshStatusOnDelete Whether to refresh [_statusFlow] after removing a corrupt blob.
     */
    private fun decryptEncryptedFile(refreshStatusOnDelete: Boolean): String? {
        if (!encryptedTokenFile.isFile) return null
        return try {
            unpackAndDecrypt(encryptedTokenFile.readBytes())
        } catch (error: Exception) {
            if (SecureApiKeyStore.isUnrecoverableCryptoError(error)) {
                if (encryptedTokenFile.exists()) {
                    encryptedTokenFile.delete()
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
     * @param payload Raw encrypted file bytes.
     */
    private fun unpackAndDecrypt(payload: ByteArray): String? {
        if (payload.size <= MIN_PAYLOAD_HEADER_BYTES) return null
        val ivLength = payload[0].toInt() and UNSIGNED_BYTE_MASK
        val cipherOffset = IV_LENGTH_PREFIX_BYTES + ivLength
        if (ivLength <= 0 || payload.size <= cipherOffset) return null
        val ivBytes = payload.copyOfRange(IV_LENGTH_PREFIX_BYTES, cipherOffset)
        val cipherBytes = payload.copyOfRange(cipherOffset, payload.size)
        return decryptBlob(ivBytes, cipherBytes)?.trim()?.takeIf(String::isNotEmpty)
    }

    /**
     * Writes `[ivLength][ivBytes][cipherBytes]` atomically via a staging `.tmp` file.
     *
     * @param ivBytes Random AES-GCM initialization vector.
     * @param cipherBytes Encrypted PAT bytes with authentication tag.
     */
    private fun writeAtomically(
        ivBytes: ByteArray,
        cipherBytes: ByteArray,
    ) {
        val parentDir = encryptedTokenFile.parentFile
        parentDir?.mkdirs()
        val cipherOffset = IV_LENGTH_PREFIX_BYTES + ivBytes.size
        val output = ByteArray(cipherOffset + cipherBytes.size)
        output[0] = ivBytes.size.toByte()
        System.arraycopy(ivBytes, 0, output, IV_LENGTH_PREFIX_BYTES, ivBytes.size)
        System.arraycopy(cipherBytes, 0, output, cipherOffset, cipherBytes.size)

        val tempFile = File(parentDir, "$ENCRYPTED_FILE_NAME.tmp")
        tempFile.writeBytes(output)
        if (tempFile.renameTo(encryptedTokenFile)) return
        if (encryptedTokenFile.exists()) {
            encryptedTokenFile.delete()
        }
        if (tempFile.renameTo(encryptedTokenFile)) return
        tempFile.copyTo(encryptedTokenFile, overwrite = true)
        tempFile.delete()
    }

    /**
     * Keystore alias, file name, and AES-256-GCM parameters for [SecureGitHubTokenStore].
     */
    companion object {
        private const val ANDROID_KEYSTORE_PROVIDER: String = "AndroidKeyStore"
        private const val KEYSTORE_ALIAS: String = "com.ravi.fit.github_feedback_aes_v1"
        private const val ENCRYPTED_FILE_NAME: String = "fit_github_feedback_pat.enc"
        private const val AES_GCM_TRANSFORMATION: String = "AES/GCM/NoPadding"
        private const val AES_KEY_SIZE_BITS: Int = 256
        private const val GCM_AUTH_TAG_BITS: Int = 128
        private const val IV_LENGTH_PREFIX_BYTES: Int = 1
        private const val MIN_PAYLOAD_HEADER_BYTES: Int = 16
        private const val UNSIGNED_BYTE_MASK: Int = 0xFF

        private fun encryptWithAndroidKeyStore(plaintext: String): Pair<ByteArray, ByteArray> {
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            return cipher.iv to cipher.doFinal(plaintext.encodeToByteArray())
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
    }
}
