package app.allfun.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts and decrypts one string with AES/GCM. Kept small so tests can fake it. */
interface SecretCipher {
    fun encrypt(plain: String): String
    fun decrypt(payload: String): String
}

/**
 * Android Keystore-backed secret storage for provider credentials.
 *
 * The key never leaves the Keystore; only the AES/GCM ciphertext is written to the
 * source database. Values written by older builds are plaintext and are returned as-is,
 * then re-sealed by [SourceHub] the next time the server is saved, so an upgrade does
 * not lose a working Jellyfin login.
 */
class SecretStore(private val cipher: SecretCipher) {

    fun seal(plain: String): String {
        if (plain.isBlank()) return ""
        if (isSealed(plain)) return plain
        return runCatching { PREFIX + cipher.encrypt(plain) }
            .getOrElse { error ->
                // Returning the plaintext here used to write the token into the source row
                // while the log claimed it was memory-only. Failing the save is the honest
                // and safer answer: the user can retry instead of leaking the credential.
                warn("Could not encrypt a credential; refusing to store it unencrypted", error)
                throw IllegalStateException("Could not encrypt the credential", error)
            }
    }

    /** Returns the plaintext for a sealed value, or the value itself for legacy rows. */
    fun open(value: String): String {
        if (value.isBlank() || !isSealed(value)) return value
        return runCatching { cipher.decrypt(value.removePrefix(PREFIX)) }
            .getOrElse {
                warn("Could not decrypt a stored credential; sign in again", it)
                ""
            }
    }

    fun isSealed(value: String): Boolean = value.startsWith(PREFIX)

    /** Logging must never turn a recoverable credential failure into a crash. */
    private fun warn(message: String, error: Throwable) {
        runCatching { Log.w(TAG, message, error) }
    }

    companion object {
        private const val TAG = "SecretStore"
        const val PREFIX = "enc:v1:"

        fun android(context: Context): SecretStore = SecretStore(AndroidKeystoreCipher(context))
    }
}

/**
 * AES-256/GCM using a non-exportable key in AndroidKeyStore. The IV travels with the
 * ciphertext; GCM authenticates it, so tampering fails closed.
 */
class AndroidKeystoreCipher(@Suppress("UNUSED_PARAMETER") context: Context) : SecretCipher {

    override fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return encode(cipher.iv) + ":" + encode(encrypted)
    }

    override fun decrypt(payload: String): String {
        val (ivPart, dataPart) = payload.split(':', limit = 2)
            .takeIf { it.size == 2 } ?: error("Malformed secret envelope")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, decode(ivPart)))
        return String(cipher.doFinal(decode(dataPart)), Charsets.UTF_8)
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun decode(value: String): ByteArray = Base64.decode(value, Base64.NO_WRAP)

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "allfun.secrets.v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
