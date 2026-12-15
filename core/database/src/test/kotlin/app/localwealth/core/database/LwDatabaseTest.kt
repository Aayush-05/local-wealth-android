package app.localwealth.core.database

import androidx.test.core.app.ApplicationProvider
import app.localwealth.core.database.entity.RawMessageEntity
import app.localwealth.core.model.Account
import app.localwealth.core.model.AccountType
import app.localwealth.core.model.Direction
import app.localwealth.core.model.MessageSource
import app.localwealth.core.model.Money
import app.localwealth.core.model.ParseStatus
import app.localwealth.core.model.Transaction
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class LwDatabaseTest {
    private lateinit var db: LwDatabase

    @Before fun setUp() { db = LwDatabase.inMemory(ApplicationProvider.getApplicationContext()) }
    @After fun tearDown() = db.close()

    @Test fun `seeds default categories on create`() = runTest {
        assertEquals(DefaultCategories.count, db.categoryDao().count())
    }

    @Test fun `raw messages are idempotent by hash`() = runTest {
        val msg = RawMessageEntity(source = MessageSource.SMS, sender = "AX-HDFCBK", body = "x",
            receivedAt = Instant.EPOCH, hash = "abc", parseStatus = ParseStatus.PENDING)
        val first = db.rawMessageDao().insert(msg)
        val second = db.rawMessageDao().insert(msg)
        assertEquals(1L, first)
        assertEquals(-1L, second)
    }

    @Test fun `net balance per account sums signed amounts`() = runTest {
        val accountId = db.accountDao().upsert(
            Account(type = AccountType.SAVINGS, institution = "HDFC", displayName = "HDFC Savings", maskedNumber = "1234").toEntity()
        )
        val txns = db.transactionDao()
        txns.insert(Transaction(accountId = accountId, amount = Money(100_000), direction = Direction.CREDIT, occurredAt = Instant.EPOCH).toEntity())
        txns.insert(Transaction(accountId = accountId, amount = Money(30_000), direction = Direction.DEBIT, occurredAt = Instant.EPOCH).toEntity())
        val net = txns.observeNetByAccount().first().single()
        assertEquals(70_000L, net.netMinor)
        assertEquals("1234", db.accountDao().findByMaskedNumber("1234").single().maskedNumber)
    }
}
