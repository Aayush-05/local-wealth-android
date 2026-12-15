package app.localwealth.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Supplies the SQLCipher passphrase: 32 random bytes generated once on first launch, stored only
 * in wrapped form (AES-256-GCM with a non-exportable Android Keystore key) in no-backup storage.
 *
 * The wrapping key intentionally does not require user authentication, so new bank messages can be
 * ingested in the background while the app is locked. The app lock protects the UI; the database
 * encryption protects data at rest and from extraction.
 */
@Singleton
class DatabasePassphraseProvider @Inject constructor(@ApplicationContext context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "db.key"))
    private var cached: ByteArray? = null

    @Synchronized
    fun get(): ByteArray {
        cached?.let { return it.copyOf() }
        val passphrase = if (file.baseFile.exists()) unwrap(file.readFully()) else create()
        cached = passphrase
        return passphrase.copyOf()
    }

    private fun create(): ByteArray = ByteArray(PASSPHRASE_BYTES).also { SecureRandom().nextBytes(it) }.also(::store)

    /** Used by restore: the restored database comes with its own passphrase, re-wrapped for this phone. */
    @Synchronized
    fun replace(passphrase: ByteArray) {
        store(passphrase)
        cached = passphrase.copyOf()
    }

    private fun store(passphrase: ByteArray) {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, wrappingKey()) }
        val blob = byteArrayOf(FORMAT_VERSION) + cipher.iv + cipher.doFinal(passphrase)
        val out = file.startWrite()
        try {
            out.write(blob)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    private fun unwrap(blob: ByteArray): ByteArray {
        check(blob.isNotEmpty() && blob[0] == FORMAT_VERSION) { "Unknown key file format" }
        val iv = blob.copyOfRange(1, 1 + IV_BYTES)
        val cipherText = blob.copyOfRange(1 + IV_BYTES, blob.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, wrappingKey(), GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(cipherText)
    }

    private fun wrappingKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val spec = KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(spec)
            generateKey()
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "lw.db.wrap.v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val PASSPHRASE_BYTES = 32
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val FORMAT_VERSION: Byte = 1
    }
}
