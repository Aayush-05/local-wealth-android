package app.localwealth.engine.categorize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SemanticMatchTest {
    // Toy 3-d "embeddings": x = food, y = medical, z = person.
    private val refs = listOf(
        SemanticMatch.Reference(floatArrayOf(1f, 0f, 0f), "Food & Dining/Restaurants"),
        SemanticMatch.Reference(floatArrayOf(0.9f, 0.1f, 0f), "Food & Dining/Restaurants"),
        SemanticMatch.Reference(floatArrayOf(0f, 1f, 0f), "Health/Medicines"),
        SemanticMatch.Reference(floatArrayOf(0.1f, 0.95f, 0f), "Health/Medicines"),
        SemanticMatch.Reference(floatArrayOf(0f, 0f, 1f), null),
    )

    @Test fun `picks the nearest category`() {
        val m = SemanticMatch(refs).match(floatArrayOf(0.95f, 0.05f, 0.1f))
        assertEquals("Food & Dining/Restaurants", m?.category)
        assertEquals("Health/Medicines", SemanticMatch(refs).match(floatArrayOf(0.05f, 2f, 0f))?.category)
    }

    @Test fun `leaves people and unclear names alone`() {
        assertNull(SemanticMatch(refs).match(floatArrayOf(0.1f, 0f, 1f)))                 // looks like a person
        assertNull(SemanticMatch(refs).match(floatArrayOf(0.7f, 0.7f, 0f)))               // halfway between two categories
        assertNull(SemanticMatch(refs, minSimilarity = 0.99f).match(floatArrayOf(0.8f, 0.3f, 0.3f))) // not close to anything
    }

    @Test fun `the user's own categories outvote built-in ones`() {
        val withUser = refs + SemanticMatch.Reference(floatArrayOf(0.6f, 0.75f, 0f), "id:42", SemanticMatch.USER_WEIGHT)
        assertEquals("id:42", SemanticMatch(withUser).match(floatArrayOf(0.62f, 0.74f, 0f))?.category)
    }

    @Test fun `every description and dictionary entry names a real category path`() {
        val known = SemanticMatch.CATEGORY_TEXT.keys.map { it.substringBefore('/') }.toSet()
        MerchantDictionary.all().forEach { assert(it.category.substringBefore('/') in known) { it } }
        assert(SemanticMatch.merchantText("  Sri Sai Medicals ") == "Merchant: Sri Sai Medicals")
    }
}
