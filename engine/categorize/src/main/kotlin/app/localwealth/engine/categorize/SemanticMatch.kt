package app.localwealth.engine.categorize

import kotlin.math.sqrt

/**
 * Category matching by meaning, for merchants no rule or dictionary entry knows ("Blue Mango Bistro",
 * "Sri Sai Medicals"). Merchant names are turned into vectors by the on-device embedding model
 * (EmbeddingGemma); this class only compares vectors, so it is plain Kotlin and fully testable.
 *
 * References come from three places: a short description of every category, the built-in merchant
 * dictionary, and merchants the user has categorised themselves (which count for more). A few
 * "not a merchant" anchors (people's names, transfers) let the matcher say "leave this alone".
 */
class SemanticMatch(
    references: List<Reference>,
    private val minSimilarity: Float = MIN_SIMILARITY,
    private val minMargin: Float = MIN_MARGIN,
    private val k: Int = 7,
) {
    /** [category] is a category path ("Food & Dining/Cafes") or "id:<n>"; null means "not a merchant, skip". */
    class Reference(val vector: FloatArray, val category: String?, val weight: Float = 1f)

    data class Match(val category: String, val similarity: Float)

    private val refs = references.map { Reference(normalize(it.vector), it.category, it.weight) }

    fun match(query: FloatArray): Match? {
        if (refs.isEmpty()) return null
        val q = normalize(query)
        val top = refs.map { it to dot(q, it.vector) }.sortedByDescending { it.second }.take(k)
        val best = top.first()
        if (best.first.category == null || best.second < minSimilarity) return null

        // Weighted vote among the nearest neighbours; the winner must also be the single closest category.
        val votes = HashMap<String?, Float>()
        top.forEach { (r, s) -> votes[r.category] = (votes[r.category] ?: 0f) + s * r.weight }
        val winner = votes.maxBy { it.value }.key ?: return null
        if (winner != best.first.category) return null

        // Must be clearly closer to the winning category than to anything else (including "not a merchant").
        val runnerUp = top.firstOrNull { it.first.category != winner }?.second ?: 0f
        if (best.second - runnerUp < minMargin) return null
        return Match(winner, best.second)
    }

    companion object {
        const val MIN_SIMILARITY = 0.5f
        const val MIN_MARGIN = 0.03f
        const val USER_WEIGHT = 2f

        /** The text that is embedded for a merchant. Same wording for queries and references. */
        fun merchantText(name: String): String = "Merchant: ${name.trim().take(80)}"

        fun normalize(v: FloatArray): FloatArray {
            var n = 0.0
            for (x in v) n += x * x
            val len = sqrt(n).toFloat()
            return if (len == 0f || len == 1f) v else FloatArray(v.size) { v[it] / len }
        }

        private fun dot(a: FloatArray, b: FloatArray): Float {
            var s = 0f
            for (i in 0 until minOf(a.size, b.size)) s += a[i] * b[i]
            return s
        }

        /** What belongs in each expense category, as merchant-like text. */
        val CATEGORY_TEXT: Map<String, String> = mapOf(
            "Food & Dining/Groceries" to "grocery store, supermarket, kirana shop, vegetables and fruits, dairy and milk, provision store",
            "Food & Dining/Restaurants" to "restaurant, dhaba, biryani house, family restaurant, bar and kitchen, mess, tiffin centre",
            "Food & Dining/Food Delivery" to "online food delivery app, cloud kitchen, pizza delivery",
            "Food & Dining/Cafes" to "cafe, coffee shop, tea stall, bakery, juice bar, ice cream parlour, sweets shop",
            "Transport/Fuel" to "petrol pump, fuel station, filling station, diesel, CNG station",
            "Transport/Cabs & Autos" to "cab ride, taxi, auto rickshaw, bike taxi",
            "Transport/Public Transport" to "metro rail, city bus, local train ticket",
            "Transport/Parking & Tolls" to "parking fee, toll plaza, FASTag recharge",
            "Shopping/Clothing" to "clothing store, fashion, apparel, footwear, tailor, garments",
            "Shopping/Electronics" to "electronics store, mobile phone shop, computer and laptop store, appliances",
            "Shopping/Online Shopping" to "online shopping marketplace, e-commerce order",
            "Bills & Utilities/Electricity" to "electricity bill, power distribution company, electricity board",
            "Bills & Utilities/Mobile & Internet" to "mobile recharge, telecom operator, broadband internet, fibre provider",
            "Bills & Utilities/Gas & Water" to "LPG gas cylinder, piped gas, water board, water supply",
            "Bills & Utilities/DTH & OTT" to "DTH recharge, cable TV, streaming service, OTT subscription",
            "Housing/Rent" to "house rent, landlord, PG accommodation, hostel rent",
            "Housing/Maintenance" to "society maintenance, apartment association, plumber, electrician, home repairs",
            "Health/Medicines" to "pharmacy, chemist, medical store, medicines",
            "Health/Doctor" to "hospital, clinic, doctor, diagnostic lab, dental clinic, eye care",
            "Health/Fitness" to "gym, fitness centre, yoga studio, sports club",
            "Entertainment/Movies & Events" to "cinema, movie tickets, multiplex, concert, event tickets",
            "Entertainment/Subscriptions" to "monthly subscription, music streaming, membership",
            "Entertainment/Games" to "gaming, game store, in-app game purchase",
            "Travel/Flights" to "airline, flight tickets, airport",
            "Travel/Hotels" to "hotel stay, resort, homestay, lodge",
            "Travel/Trains & Buses" to "railway reservation, IRCTC train ticket, intercity bus booking",
            "Education" to "school fees, college, coaching institute, online course, books and stationery",
            "Personal Care" to "salon, barber, beauty parlour, spa, cosmetics",
            "Family & Gifts" to "gift shop, flowers, toys, donation, temple",
            "Insurance" to "insurance premium, life insurance, health insurance",
            "EMI & Loans" to "loan EMI, finance company, NBFC, consumer durable loan, pay later repayment",
            "Investments/PPF / NPS / EPF" to "PPF deposit, NPS contribution, provident fund",
            "Investments/Mutual Funds & SIP" to "mutual fund, SIP, investment platform",
            "Investments/Stocks" to "stock broker, share trading, demat account",
            "Investments/Gold" to "jewellery store, gold, silver",
            "Taxes & Fees/Taxes" to "income tax, GST payment, property tax, government fee",
        )

        /** Anchors for things that aren't merchants. Matching these leaves the transaction uncategorised. */
        val NOT_A_MERCHANT: List<String> = listOf(
            "a person's name", "payment to a friend", "money sent to family", "Rahul Sharma", "Priya Singh",
            "Mohammed Irfan", "Lakshmi Narayanan", "Gurpreet Kaur", "Suresh Kumar", "Anjali Verma",
        )
    }
}
