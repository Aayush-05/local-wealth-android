package app.localwealth.core.security

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Backup files: PBKDF2-HMAC-SHA256 (600k iterations) from the user's backup password, then AES-256-GCM.
 * Without the password the file is useless; LW can't recover a forgotten one.
 */
object BackupCrypto {
    class WrongPassword : Exception("Wrong password or damaged backup")
    class NotABackup : Exception("This file isn't an LW backup")

    private val MAGIC = "LWBK".toByteArray()
    private const val VERSION = 1
    const val ITERATIONS = 600_000

    fun encrypt(password: CharArray, payload: ByteArray, iterations: Int = ITERATIONS): ByteArray {
        val rnd = SecureRandom()
        val salt = ByteArray(16).also(rnd::nextBytes)
        val iv = ByteArray(12).also(rnd::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(128, iv)) }
        val header = ByteArrayOutputStream().also { b -> DataOutputStream(b).use { it.write(MAGIC); it.writeInt(VERSION); it.write(salt); it.writeInt(iterations); it.write(iv) } }.toByteArray()
        cipher.updateAAD(header)
        return header + cipher.doFinal(payload)
    }

    fun decrypt(password: CharArray, blob: ByteArray): ByteArray {
        val input = DataInputStream(blob.inputStream())
        val magic = ByteArray(4).also { if (blob.size < 40) throw NotABackup(); input.readFully(it) }
        if (!magic.contentEquals(MAGIC) || input.readInt() != VERSION) throw NotABackup()
        val salt = ByteArray(16).also(input::readFully)
        val iterations = input.readInt().also { if (it !in 10_000..10_000_000) throw NotABackup() }
        val iv = ByteArray(12).also(input::readFully)
        val headerLen = 4 + 4 + 16 + 4 + 12
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(128, iv)) }
        cipher.updateAAD(blob, 0, headerLen)
        return try { cipher.doFinal(blob, headerLen, blob.size - headerLen) } catch (_: AEADBadTagException) { throw WrongPassword() }
    }

    private fun key(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally { spec.clearPassword() }
    }

    /** Payload layout: passphrase length, passphrase, database bytes. */
    fun pack(passphrase: ByteArray, database: ByteArray): ByteArray =
        ByteArrayOutputStream(database.size + 64).also { b -> DataOutputStream(b).use { it.writeInt(passphrase.size); it.write(passphrase); it.write(database) } }.toByteArray()

    fun unpack(payload: ByteArray): Pair<ByteArray, ByteArray> {
        val n = DataInputStream(payload.inputStream()).readInt()
        require(n in 16..256) { "Bad payload" }
        return payload.copyOfRange(4, 4 + n) to payload.copyOfRange(4 + n, payload.size)
    }
}
