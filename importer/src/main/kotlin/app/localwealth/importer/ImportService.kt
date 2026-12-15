package app.localwealth.importer

import android.content.Context
import android.net.Uri
import app.localwealth.core.data.IngestionProcessor
import app.localwealth.core.data.LedgerWriter
import app.localwealth.core.database.LwDatabase
import app.localwealth.core.database.entity.RawMessageEntity
import app.localwealth.core.model.Account
import app.localwealth.core.model.Channel
import app.localwealth.core.model.MessageSource
import app.localwealth.core.model.ParseStatus
import app.localwealth.parser.EventKind
import app.localwealth.parser.ParseResult
import app.localwealth.parser.ParsedEvent
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface ImportPreview {
    data class Rows(val rows: List<ImportedRow>, val source: MessageSource) : ImportPreview
    data object NeedsPassword : ImportPreview
    data class Failed(val reason: String) : ImportPreview
}

data class ImportResult(val created: Int, val merged: Int, val skipped: Int)

@Singleton
class ImportService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: LwDatabase,
    private val writer: LedgerWriter,
) {
    private val zone = ZoneId.of("Asia/Kolkata")

    suspend fun read(uri: Uri, password: String? = null): ImportPreview = withContext(Dispatchers.IO) {
        val type = context.contentResolver.getType(uri).orEmpty()
        val name = uri.lastPathSegment.orEmpty().lowercase()
        try {
            if (type.contains("pdf") || name.endsWith(".pdf")) {
                PDFBoxResourceLoader.init(context)
                val text = context.contentResolver.openInputStream(uri)!!.use { input ->
                    (if (password.isNullOrEmpty()) PDDocument.load(input) else PDDocument.load(input, password)).use { PDFTextStripper().apply { sortByPosition = true }.getText(it) }
                }
                val rows = StatementTextParser.parse(text)
                if (rows.isEmpty()) ImportPreview.Failed("Couldn't find transactions in this PDF. Scanned statements aren't supported yet; try the CSV or Excel export from your bank.")
                else ImportPreview.Rows(rows, MessageSource.STATEMENT)
            } else {
                val text = context.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                val rows = CsvStatementParser.parse(text)
                if (rows.isEmpty()) ImportPreview.Failed("Couldn't find a date and amount column in this file.") else ImportPreview.Rows(rows, MessageSource.CSV)
            }
        } catch (_: InvalidPasswordException) {
            ImportPreview.NeedsPassword
        } catch (e: Exception) {
            ImportPreview.Failed("Couldn't read this file (${e.javaClass.simpleName}).")
        }
    }

    /** Rows go through the same ledger pipeline as SMS, so overlapping periods merge instead of doubling. */
    suspend fun commit(rows: List<ImportedRow>, source: MessageSource, account: Account?): ImportResult {
        var created = 0; var merged = 0; var skipped = 0
        for (r in rows) {
            val at = r.date.atTime(12, 0).atZone(zone).toInstant()
            val body = "${r.date} ${r.description} ${r.direction} ${r.amount.minor}"
            val id = db.rawMessageDao().insert(RawMessageEntity(source = source, sender = account?.institution ?: "import", body = body, receivedAt = at,
                hash = IngestionProcessor.hash(source, account?.id?.toString(), body, at), parseStatus = ParseStatus.PENDING))
            if (id < 0) { skipped++; continue }
            val raw = db.rawMessageDao().byIds(listOf(id)).first()
            val event = ParsedEvent(
                kind = EventKind.TRANSACTION, amount = r.amount, direction = r.direction, occurredAt = at,
                institution = account?.institution, accountHint = account?.maskedNumber, accountTypeHint = account?.type,
                channel = guessChannel(r.description), counterparty = r.description.take(60), refNumber = null,
                balance = null, confidence = 0.85f, parserId = "import.${source.name.lowercase()}",
            )
            when (writer.apply(raw, ParseResult.Parsed(event))) {
                LedgerWriter.Outcome.CREATED, LedgerWriter.Outcome.NEEDS_REVIEW -> created++
                LedgerWriter.Outcome.MERGED -> merged++
                else -> skipped++
            }
        }
        return ImportResult(created, merged, skipped)
    }

    suspend fun scanReceipt(uri: Uri): Receipt = withContext(Dispatchers.Default) {
        val image = InputImage.fromFilePath(context, uri)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val text = suspendCancellableCoroutine { cont ->
                recognizer.process(image).addOnSuccessListener { cont.resume(it.text) }.addOnFailureListener { cont.resumeWithException(it) }
            }
            ReceiptParser.parse(text)
        } finally { recognizer.close() }
    }

    private fun guessChannel(d: String): Channel = when {
        d.contains("UPI", true) -> Channel.UPI
        d.contains("POS", true) || d.contains("CARD", true) -> Channel.CARD
        d.contains("ATM", true) || d.contains("CASH WDL", true) -> Channel.ATM
        d.contains("NEFT", true) || d.contains("IMPS", true) || d.contains("RTGS", true) -> Channel.NETBANKING
        d.contains("NACH", true) || d.contains("ECS", true) || d.contains("ACH", true) -> Channel.AUTO_DEBIT
        else -> Channel.OTHER
    }
}
