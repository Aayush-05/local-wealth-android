package app.localwealth.core.model

enum class CategoryType { EXPENSE, INCOME, TRANSFER }

data class Category(
    val id: Long = 0,
    val parentId: Long? = null,
    val name: String,
    /** Material Symbols icon name, resolved by the UI. */
    val icon: String,
    val type: CategoryType,
    val isSystem: Boolean = false,
)

data class Merchant(
    val id: Long = 0,
    val name: String,
    val aliases: List<String> = emptyList(),
    val defaultCategoryId: Long? = null,
)

/**
 * A categorization rule. Matchers and actions are stored as JSON so new rule kinds don't need
 * schema changes; the rules engine (phase 4) owns their format.
 */
data class Rule(
    val id: Long = 0,
    val matcherJson: String,
    val actionJson: String,
    val priority: Int = 0,
    val createdFromCorrection: Boolean = false,
    val enabled: Boolean = true,
)
