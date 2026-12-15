package app.localwealth.core.database

import androidx.sqlite.db.SupportSQLiteDatabase
import app.localwealth.core.model.CategoryType

/** Starter categories, created once with the database. Users can rename, add or hide them. */
internal object DefaultCategories {
    private data class Seed(val name: String, val icon: String, val type: CategoryType, val children: List<Pair<String, String>> = emptyList())

    private val seeds = listOf(
        Seed("Food & Dining", "restaurant", CategoryType.EXPENSE, listOf("Groceries" to "local_grocery_store", "Restaurants" to "restaurant", "Food Delivery" to "delivery_dining", "Cafes" to "local_cafe")),
        Seed("Transport", "directions_car", CategoryType.EXPENSE, listOf("Fuel" to "local_gas_station", "Cabs & Autos" to "local_taxi", "Public Transport" to "train", "Parking & Tolls" to "local_parking")),
        Seed("Shopping", "shopping_bag", CategoryType.EXPENSE, listOf("Clothing" to "checkroom", "Electronics" to "devices", "Online Shopping" to "shopping_cart")),
        Seed("Bills & Utilities", "receipt_long", CategoryType.EXPENSE, listOf("Electricity" to "bolt", "Mobile & Internet" to "wifi", "Gas & Water" to "water_drop", "DTH & OTT" to "live_tv")),
        Seed("Housing", "home", CategoryType.EXPENSE, listOf("Rent" to "key", "Maintenance" to "handyman")),
        Seed("Health", "favorite", CategoryType.EXPENSE, listOf("Medicines" to "medication", "Doctor" to "stethoscope", "Fitness" to "fitness_center")),
        Seed("Entertainment", "movie", CategoryType.EXPENSE, listOf("Movies & Events" to "theaters", "Subscriptions" to "subscriptions", "Games" to "sports_esports")),
        Seed("Travel", "flight", CategoryType.EXPENSE, listOf("Flights" to "flight", "Hotels" to "hotel", "Trains & Buses" to "directions_bus")),
        Seed("Education", "school", CategoryType.EXPENSE),
        Seed("Personal Care", "spa", CategoryType.EXPENSE),
        Seed("Family & Gifts", "card_giftcard", CategoryType.EXPENSE),
        Seed("EMI & Loans", "account_balance", CategoryType.EXPENSE),
        Seed("Insurance", "shield", CategoryType.EXPENSE),
        Seed("Taxes & Fees", "gavel", CategoryType.EXPENSE, listOf("Bank Charges" to "account_balance_wallet", "Taxes" to "request_quote")),
        Seed("Investments", "trending_up", CategoryType.EXPENSE, listOf("Mutual Funds & SIP" to "show_chart", "Stocks" to "candlestick_chart", "PPF / NPS / EPF" to "savings", "Gold" to "diamond")),
        Seed("Cash Withdrawal", "local_atm", CategoryType.EXPENSE),
        Seed("Miscellaneous", "category", CategoryType.EXPENSE),
        Seed("Salary", "work", CategoryType.INCOME),
        Seed("Business Income", "storefront", CategoryType.INCOME),
        Seed("Interest & Dividends", "percent", CategoryType.INCOME),
        Seed("Refunds & Cashback", "currency_exchange", CategoryType.INCOME),
        Seed("Other Income", "add_card", CategoryType.INCOME),
        Seed("Transfer", "sync_alt", CategoryType.TRANSFER),
        Seed("Credit Card Payment", "credit_card", CategoryType.TRANSFER),
    )

    fun insertInto(db: SupportSQLiteDatabase) {
        seeds.forEach { seed ->
            val parentId = insert(db, null, seed.name, seed.icon, seed.type)
            seed.children.forEach { (name, icon) -> insert(db, parentId, name, icon, seed.type) }
        }
    }

    private fun insert(db: SupportSQLiteDatabase, parentId: Long?, name: String, icon: String, type: CategoryType): Long {
        db.execSQL(
            "INSERT INTO categories (parent_id, name, icon, type, is_system) VALUES (?, ?, ?, ?, 1)",
            arrayOf<Any?>(parentId, name, icon, type.name),
        )
        db.query("SELECT last_insert_rowid()").use { c -> c.moveToFirst(); return c.getLong(0) }
    }

    val count: Int get() = seeds.size + seeds.sumOf { it.children.size }
}
