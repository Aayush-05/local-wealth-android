package app.localwealth.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ModelRoutingTest {
    private val small = File("lw-extractor.task")
    private val big = File("gemma3-1b-it-int4.task")
    private fun status(
        nano: NanoState = NanoState.Unsupported,
        extractor: PackState = PackState.Ready(listOf(small)),
        embedder: PackState = PackState.Ready(listOf(File("e.tflite"), File("sp.model"))),
        assistant: PackState = PackState.Ready(listOf(big)),
    ) = AiStatus(nano, mapOf(AiRole.EXTRACTOR to extractor, AiRole.EMBEDDER to embedder, AiRole.ASSISTANT to assistant))

    @Test fun `messages go to LW's own model, one model only`() {
        assertEquals(listOf(LlmChoice.Gemma(small, "LW model")), modelOrder(LlmTask.EXTRACT, status(nano = NanoState.Ready)))
        assertEquals(listOf(LlmChoice.Nano), modelOrder(LlmTask.EXTRACT, status(nano = NanoState.Ready, extractor = PackState.NotIncluded)))
    }

    @Test fun `questions go to the biggest model first, then fall back`() {
        assertEquals(listOf(LlmChoice.Nano, LlmChoice.Gemma(big, "Gemma 3 1B")), modelOrder(LlmTask.PLAN, status(nano = NanoState.Ready)))
        assertEquals(
            listOf(LlmChoice.Gemma(big, "Gemma 3 1B"), LlmChoice.Gemma(small, "LW model")),
            modelOrder(LlmTask.PLAN, status()),
        )
        assertEquals(listOf(LlmChoice.Gemma(small, "LW model")), modelOrder(LlmTask.PLAN, status(assistant = PackState.NotForThisPhone)))
        assertTrue(modelOrder(LlmTask.PLAN, status(extractor = PackState.Unavailable, assistant = PackState.Unavailable)).isEmpty())
    }

    @Test fun `settings explain each job in plain words`() {
        val rows = describe(status(assistant = PackState.NotForThisPhone, embedder = PackState.Downloading(40)))
        assertEquals(listOf("Reading messages", "Smart categories", "Ask LW"), rows.map { it.job })
        assertEquals("LW model", rows[0].model)
        assertEquals("Downloading 40%", rows[1].model)
        assertEquals("LW model", rows[2].model)
        assertTrue(rows[2].detail.contains("6 GB"))

        val sideloaded = describe(status(extractor = PackState.Unavailable, embedder = PackState.Unavailable, assistant = PackState.Unavailable))
        assertTrue(sideloaded.all { it.model == "Rules only" && it.detail.contains("Google Play") })
        assertEquals("Gemini Nano", describe(status(nano = NanoState.Ready, assistant = PackState.NotForThisPhone))[2].model)
    }

    @Test fun `stops reading once the answer is a complete JSON object`() {
        assertTrue(!completeJson("Sure! {\"intent\":\"sum\",\"merchant\":\"Swi"))
        assertTrue(completeJson("{\"intent\":\"sum\"} and then it keeps talking"))
        assertTrue(!completeJson("{\"counterparty\":\"A}B{C\""))   // braces inside a string don't count
        assertTrue(completeJson("{\"a\":{\"b\":1}}"))
    }
}
