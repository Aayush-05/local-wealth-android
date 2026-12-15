package app.localwealth.engine.categorize

import app.localwealth.core.model.Channel
import app.localwealth.core.model.Direction
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What a rule matches on. All set fields must match. */
@Serializable
data class RuleMatcher(
    val merchantKey: String? = null,
    val counterpartyContains: String? = null,
    val direction: Direction? = null,
    val channel: Channel? = null,
    val minAmountMinor: Long? = null,
    val maxAmountMinor: Long? = null,
)

/** What a rule does when it matches. */
@Serializable
data class RuleAction(
    val categoryId: Long? = null,
    val markAsTransfer: Boolean = false,
    val renameMerchantTo: String? = null,
)

object RuleCodec {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = false }
    fun encode(m: RuleMatcher): String = json.encodeToString(RuleMatcher.serializer(), m)
    fun encode(a: RuleAction): String = json.encodeToString(RuleAction.serializer(), a)
    fun matcher(s: String): RuleMatcher = json.decodeFromString(RuleMatcher.serializer(), s)
    fun action(s: String): RuleAction = json.decodeFromString(RuleAction.serializer(), s)
}
