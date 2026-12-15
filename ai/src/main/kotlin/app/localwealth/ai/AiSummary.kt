package app.localwealth.ai

/** One line in Settings → On-device AI: what does this job, in plain words. */
data class AiRow(val job: String, val model: String, val detail: String)

/** Plain-language status of each AI job, for Settings. Pure, so it's tested without a phone. */
fun describe(s: AiStatus): List<AiRow> {
    val extractor = s.packs[AiRole.EXTRACTOR]
    val embedder = s.packs[AiRole.EMBEDDER]
    val assistant = s.packs[AiRole.ASSISTANT]
    val nano = s.nano == NanoState.Ready

    val reading = when {
        extractor is PackState.Ready -> AiRow(READING, "LW model", "Gemma 3 270M trained on Indian bank messages. Reads the ones the rules don't recognise.")
        nano -> AiRow(READING, "Gemini Nano", "Reads bank messages the rules don't recognise.")
        s.ready(AiRole.ASSISTANT) != null -> AiRow(READING, "Gemma 3 1B", "Reads bank messages the rules don't recognise.")
        s.imported != null -> AiRow(READING, "Your model file", "Reads bank messages the rules don't recognise.")
        else -> pending(READING, extractor) ?: AiRow(READING, "Rules only", "")
    }
    val categories = when (embedder) {
        is PackState.Ready -> AiRow(CATEGORIES, "EmbeddingGemma", "Suggests categories for shops LW doesn't know, by what their name means.")
        else -> pending(CATEGORIES, embedder) ?: AiRow(CATEGORIES, "Rules only", "")
    }
    val ask = when {
        nano -> AiRow(ASK, "Gemini Nano", "Understands questions in your own words. LW does the maths.")
        assistant is PackState.Ready -> AiRow(ASK, "Gemma 3 1B", "Understands questions in your own words. LW does the maths.")
        s.imported != null -> AiRow(ASK, "Your model file", "Understands questions in your own words. LW does the maths.")
        extractor is PackState.Ready -> AiRow(
            ASK, "LW model",
            if (assistant == PackState.NotForThisPhone) "Understands common questions. A larger model needs 6 GB of RAM or more."
            else "Understands common questions.",
        )
        assistant == PackState.NotForThisPhone -> AiRow(ASK, "Rules only", "A larger model needs 6 GB of RAM or more.")
        else -> pending(ASK, assistant) ?: AiRow(ASK, "Rules only", "")
    }
    return listOf(reading, categories, ask)
}

private fun pending(job: String, p: PackState?): AiRow? = when (p) {
    null, PackState.Checking -> AiRow(job, "Checking…", "")
    is PackState.Downloading -> AiRow(job, "Downloading ${p.percent}%", "Google Play is downloading it. LW itself has no internet access.")
    PackState.NeedsConfirmation -> AiRow(job, "Waiting for Wi-Fi", "A large download. Connect to Wi-Fi, or allow mobile data below.")
    PackState.NotForThisPhone -> AiRow(job, "Rules only", "This model needs 6 GB of RAM or more.")
    PackState.NotIncluded -> AiRow(job, "Rules only", "This version of LW doesn't include the model yet.")
    PackState.Unavailable -> AiRow(job, "Rules only", "The model comes with LW from Google Play.")
    is PackState.Ready -> null
}

private const val READING = "Reading messages"
private const val CATEGORIES = "Smart categories"
private const val ASK = "Ask LW"
