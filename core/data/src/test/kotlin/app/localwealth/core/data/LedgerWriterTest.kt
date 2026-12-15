package app.localwealth.core.data

import androidx.test.core.app.ApplicationProvider
import app.localwealth.core.database.LwDatabase
import app.localwealth.core.database.entity.RawMessageEntity
import app.localwealth.core.model.AccountType
import app.localwealth.core.model.MessageSource
import app.localwealth.core.model.RefundStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.ZonedDateTime
import java.time.ZoneId

/** End-to-end: raw messages in, ledger out. */
@RunWith(RobolectricTestRunner::class)
class LedgerWriterTest {
    private lateinit var db: LwDatabase
    private lateinit var processor: IngestionProcessor
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(d: Int, h: Int, m: Int = 0): Instant = ZonedDateTime.of(2025, 12, d, h, m, 0, 0, zone).toInstant()

    @Before fun setUp() {
        db = LwDatabase.inMemory(ApplicationProvider.getApplicationContext())
        val writer = LedgerWriter(db, CategoryDirectory(db.categoryDao()))
        processor = IngestionProcessor(db.rawMessageDao(), writer, object : FallbackExtractor {
            override suspend fun extract(raw: RawMessageEntity) = null
        })
    }

    @After fun tearDown() = db.close()

    private suspend fun sms(sender: String, body: String, at: Instant) = processor.store(MessageSource.SMS, sender, body, at)
    private suspend fun notif(pkg: String, body: String, at: Instant) = processor.store(MessageSource.NOTIFICATION, pkg, body, at)

    @Test fun `full pipeline`() = runTest {
        sms("AX-HDFCBK", "Update! INR 85,000.00 deposited in HDFC Bank A/c XX1234 on 01-DEC-25 for NEFT Cr-ACME TECHNOLOGIES-SALARY DEC 2025. Avl bal INR 1,02,000.00", at(1, 10))
        // The same coffee from SMS and from the GPay notification: one transaction.
        sms("AX-HDFCBK", "Sent Rs.320.00 From HDFC Bank A/C *1234 To CHAI POINT On 02/12/25 Ref 534600000001", at(2, 9, 0))
        notif("com.google.android.apps.nbu.paisa.user", "Paid ₹320 to Chai Point", at(2, 9, 1))
        // Card spend, then the card bill paid from savings: a transfer, not spending.
        sms("AD-AXISBK", "Spent INR 2,349.00 on Axis Bank Card no. XX4321 at AMAZON on 03-12-25. Avl Lmt INR 1,45,230.50", at(3, 18))
        sms("VM-AXISCC", "Statement for Axis Bank Credit Card XX4321 generated. Total Amt Due: Rs 2,349.00, Min Amt Due: Rs 120.00. Due Date: 02-Jan-26.", at(5, 8))
        sms("AX-HDFCBK", "Sent Rs.2349.00 From HDFC Bank A/C *1234 To CRED On 06/12/25 Ref 534600000002", at(6, 11))
        sms("AD-AXISBK", "Payment of Rs 2,349.00 received towards your Axis Bank Credit Card XX4321. Thank you.", at(6, 12))
        // Failed UPI where the bank had debited, then the refund.
        sms("AX-HDFCBK", "Sent Rs.799.00 From HDFC Bank A/C *1234 To ZOMATO On 07/12/25 Ref 534600000003", at(7, 20))
        sms("JD-HDFCBK", "Your UPI transaction of Rs.799.00 to zomato@hdfcbank has FAILED. Amount debited will be refunded. Ref 534600000003", at(7, 20, 1))
        sms("AX-HDFCBK", "Rs.799.00 refund credited to your HDFC Bank A/c XX1234 for UPI txn on 09-12-25", at(9, 10))
        // Noise.
        sms("AX-HDFCBK", "OTP for txn of Rs 2,349.00 is 482910. Do not share.", at(3, 17))

        val stats = processor.processPending()

        val accounts = db.accountDao().all()
        assertEquals(setOf("1234", "4321"), accounts.mapNotNull { it.maskedNumber }.toSet())
        assertEquals(AccountType.CREDIT_CARD, accounts.single { it.maskedNumber == "4321" }.type)

        val txns = db.transactionQueryDao().observeRecent(100).first()
        // salary, coffee (merged), amazon, payment debit, card credit, zomato debit, failed, refund
        assertEquals(8, txns.size)
        assertEquals(1, stats.merged)
        assertEquals("Salary", txns.single { it.txn.amountMinor == 8_500_000L }.categoryName)
        assertEquals("Cafes", txns.single { it.txn.amountMinor == 32_000L }.categoryName)
        assertEquals("Chai Point", txns.single { it.txn.amountMinor == 32_000L }.merchantName)

        val transferLegs = txns.filter { it.txn.amountMinor == 234_900L && it.txn.transferGroupId != null }
        assertEquals(2, transferLegs.size)
        assertEquals(setOf("Credit Card Payment"), transferLegs.map { it.categoryName }.toSet())
        assertNull(txns.single { it.txn.amountMinor == 234_900L && it.txn.transferGroupId == null }.txn.transferGroupId)

        val statement = db.cardStatementDao().latest(accounts.single { it.maskedNumber == "4321" }.id)
        assertNotNull(statement)
        assertEquals(234_900L, statement!!.paidMinor)

        val refunds = db.pendingRefundDao().observeOpen().first()
        assertEquals(0, refunds.size)
        assertEquals(RefundStatus.RECEIVED, db.pendingRefundDao().forTransaction(txns.first { it.txn.amountMinor == 79_900L && it.txn.direction.name == "DEBIT" && it.txn.status.name == "POSTED" }.txn.id)!!.status)

        val balance = db.balanceSnapshotDao().latest(accounts.single { it.maskedNumber == "1234" }.id)
        assertEquals(10_200_000L, balance!!.balanceMinor)
    }

    @Test fun `correction teaches merchant category`() = runTest {
        sms("AX-HDFCBK", "Sent Rs.500.00 From HDFC Bank A/C *1234 To RAJU TEA STALL On 02/12/25 Ref 534600000010", at(2, 9))
        sms("AX-HDFCBK", "Sent Rs.60.00 From HDFC Bank A/C *1234 To RAJU TEA STALL On 03/12/25 Ref 534600000011", at(3, 9))
        processor.processPending()
        val rows = db.transactionQueryDao().observeRecent(10).first()
        val cafes = CategoryDirectory(db.categoryDao()).idFor("Food & Dining/Cafes")!!
        Corrections(db).setCategory(rows.first().txn.id, cafes, applyToMerchant = true)
        assertEquals(setOf(cafes), db.transactionQueryDao().observeRecent(10).first().map { it.txn.categoryId }.toSet())
        // A new payment to the same place is categorized by the learned rule.
        sms("AX-HDFCBK", "Sent Rs.40.00 From HDFC Bank A/C *1234 To RAJU TEA STALL On 04/12/25 Ref 534600000012", at(4, 9))
        processor.processPending()
        assertEquals(cafes, db.transactionQueryDao().observeRecent(10).first().first().txn.categoryId)
    }
}
