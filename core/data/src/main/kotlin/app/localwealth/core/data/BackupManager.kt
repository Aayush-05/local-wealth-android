package app.localwealth.core.data

import android.content.Context
import android.net.Uri
import app.localwealth.core.database.LwDatabase
import app.localwealth.core.security.BackupCrypto
import app.localwealth.core.security.DatabasePassphraseProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Encrypted backup to a file the user picks (Drive, USB, anywhere). LW itself never uploads it. */
@Singleton
class BackupManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: LwDatabase,
    private val passphrase: DatabasePassphraseProvider,
) {
    suspend fun export(to: Uri, password: CharArray) = withContext(Dispatchers.IO) {
        db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        val dbFile = context.getDatabasePath(LwDatabase.NAME)
        val blob = BackupCrypto.encrypt(password, BackupCrypto.pack(passphrase.get(), dbFile.readBytes()))
        context.contentResolver.openOutputStream(to, "wt")!!.use { it.write(blob) }
    }

    /** Replaces everything on this phone with the backup. The app must restart afterwards. */
    suspend fun restore(from: Uri, password: CharArray) = withContext(Dispatchers.IO) {
        val blob = context.contentResolver.openInputStream(from)!!.use { it.readBytes() }
        val (pass, bytes) = BackupCrypto.unpack(BackupCrypto.decrypt(password, blob))
        db.close()
        val dbFile = context.getDatabasePath(LwDatabase.NAME)
        listOf("-wal", "-shm", "-journal").forEach { File(dbFile.path + it).delete() }
        val tmp = File(dbFile.path + ".restore")
        tmp.writeBytes(bytes)
        check(tmp.renameTo(dbFile) || run { dbFile.delete(); tmp.renameTo(dbFile) }) { "Couldn't replace the database" }
        passphrase.replace(pass)
    }
}
