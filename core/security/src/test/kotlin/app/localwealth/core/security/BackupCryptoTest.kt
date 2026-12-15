package app.localwealth.core.security

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class BackupCryptoTest {
    @Test fun `round trip`() {
        val payload = BackupCrypto.pack(ByteArray(32) { it.toByte() }, "SQLite format 3".toByteArray())
        val blob = BackupCrypto.encrypt("correct horse".toCharArray(), payload, iterations = 10_000)
        val (pass, db) = BackupCrypto.unpack(BackupCrypto.decrypt("correct horse".toCharArray(), blob))
        assertArrayEquals(ByteArray(32) { it.toByte() }, pass)
        assertArrayEquals("SQLite format 3".toByteArray(), db)
    }

    @Test(expected = BackupCrypto.WrongPassword::class) fun `wrong password`() {
        val blob = BackupCrypto.encrypt("a".toCharArray(), BackupCrypto.pack(ByteArray(32), ByteArray(10)), iterations = 10_000)
        BackupCrypto.decrypt("b".toCharArray(), blob)
    }

    @Test(expected = BackupCrypto.WrongPassword::class) fun `tampered header`() {
        val blob = BackupCrypto.encrypt("a".toCharArray(), BackupCrypto.pack(ByteArray(32), ByteArray(10)), iterations = 10_000)
        blob[10] = (blob[10] + 1).toByte() // salt byte: authenticated as AAD
        BackupCrypto.decrypt("a".toCharArray(), blob)
    }

    @Test(expected = BackupCrypto.NotABackup::class) fun `random file`() {
        BackupCrypto.decrypt("a".toCharArray(), ByteArray(100))
    }
}
