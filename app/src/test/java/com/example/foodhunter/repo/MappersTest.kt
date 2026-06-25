package com.example.foodhunter.repo

import com.example.foodhunter.model.DishDetails
import com.example.foodhunter.model.IngredientLine
import com.example.foodhunter.testutil.rawMealOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MappersTest {

    @Test
    fun toDish_copiesAllNonNullableFieldsAndFillsBlankThumbWithEmptyString() {
        val dish = rawMealOf(id = "1", name = "Pad Thai", category = "Noodles", area = "Thai").toDish()

        assertEquals("1", dish.id)
        assertEquals("Pad Thai", dish.name)
        assertEquals("Noodles", dish.category)
        assertEquals("Thai", dish.area)
        assertEquals("", dish.thumb)
    }

    @Test
    fun toDishDetails_collapsesNullCategoryAndAreaToEmDash() {
        val details = rawMealOf(id = "1", name = "Soup", category = null, area = null)
            .toDishDetails(now = 100L)

        assertEquals("—", details.category)
        assertEquals("—", details.area)
        assertEquals(100L, details.fetchedAt)
    }

    @Test
    fun toDishDetails_skipsBlankIngredientsAndTrimsValues() {
        val details = rawMealOf(
            id = "1",
            name = "Soup",
            ingredients = listOf(
                " Onion " to " 1 pc ",
                " " to "skip",
                "Garlic" to "2 cloves"
            )
        ).toDishDetails(now = 0L)

        assertEquals(
            listOf(
                IngredientLine("Onion", "1 pc"),
                IngredientLine("Garlic", "2 cloves")
            ),
            details.ingredients
        )
    }

    @Test
    fun toCacheEntity_andBack_roundTripsIngredients() {
        val original = DishDetails(
            id = "x1",
            name = "Sushi",
            thumb = "thumb",
            category = "Asian",
            area = "Japan",
            instructions = "Roll it",
            youtube = null,
            ingredients = listOf(
                IngredientLine("Rice", "200 g"),
                IngredientLine("Nori", "2 sheets")
            ),
            fetchedAt = 1_000L,
            isStale = false
        )

        val entity = original.toCacheEntity(now = 1_000L)
        val restored = entity.toDetails(now = 1_000L, ttlMs = Long.MAX_VALUE)

        assertEquals(original.ingredients, restored.ingredients)
        assertEquals(original.category, restored.category)
        assertEquals(original.area, restored.area)
        assertTrue(entity.hasFullDetails)
    }

    @Test
    fun toDetails_marksStaleWhenFetchTimeOlderThanTtl() {
        val entity = DishDetails(
            id = "x",
            name = "Steak",
            thumb = "",
            category = "Meat",
            area = "—",
            instructions = "Grill",
            youtube = null,
            ingredients = emptyList(),
            fetchedAt = 0L
        ).toCacheEntity(now = 0L)

        val withinTtl = entity.toDetails(now = 100L, ttlMs = 1_000L)
        val past = entity.toDetails(now = 2_000L, ttlMs = 1_000L)

        assertTrue(!withinTtl.isStale)
        assertTrue(past.isStale)
    }

    @Test
    fun parseIngredients_handlesEmptyAndMalformedJson() {
        assertEquals(emptyList<IngredientLine>(), "".parseIngredients())
        assertEquals(emptyList<IngredientLine>(), "not-json".parseIngredients())
        assertEquals(
            listOf(IngredientLine("Salt", "1 tsp")),
            """[{"what":"Salt","howMuch":"1 tsp"}]""".parseIngredients()
        )
    }
}
