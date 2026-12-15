package app.localwealth.core.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.localwealth.core.security.DatabasePassphraseProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EncryptedDatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun databaseFileIsEncryptedAndReopensWithWrappedKey() = runTest {
        context.deleteDatabase(LwDatabase.NAME)
        val provider = DatabasePassphraseProvider(context)
        val passphrase = provider.get()

        val db = LwDatabase.encrypted(context, passphrase)
        assertEquals(DefaultCategories.count, db.categoryDao().count())
        db.close()

        val header = context.getDatabasePath(LwDatabase.NAME).inputStream().use { it.readNBytes(16) }
        assertFalse("Database must not be plain SQLite", String(header).startsWith("SQLite format 3"))

        // A fresh provider must unwrap the same passphrase from the Keystore-wrapped file.
        val again = DatabasePassphraseProvider(context).get()
        assertArrayEquals(passphrase, again)
        val reopened = LwDatabase.encrypted(context, again)
        assertEquals(DefaultCategories.count, reopened.categoryDao().count())
        reopened.close()
    }
}
