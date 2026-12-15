package app.localwealth.ai

import app.localwealth.core.data.FallbackExtractor
import app.localwealth.core.database.entity.RawMessageEntity
import app.localwealth.parser.ParseResult
import app.localwealth.parser.SenderRegistry
import javax.inject.Inject
import javax.inject.Singleton

/** Second reader for messages the rules couldn't parse. Only for known financial senders, to save battery. */
@Singleton
class AiFallbackExtractor @Inject constructor(private val llm: LlmEngine) : FallbackExtractor {
    override suspend fun extract(raw: RawMessageEntity): ParseResult? {
        val inst = SenderRegistry.institution(raw.sender)
        if (inst == null && raw.source.name == "SMS") return null
        return llm.ask(LlmTask.EXTRACT, ExtractionPrompt.build(raw.sender, raw.body)) { out ->
            ExtractionPrompt.parse(out, raw.sender, raw.body, raw.receivedAt, inst?.name)
        }
    }
}
