package com.vidrierapp.server.service

import com.vidrierapp.server.ports.category.CategoryAliasRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CategoryNormalizerTest {
    @Test
    fun `sanitizes accents punctuation and whitespace`() {
        val normalizer = CategoryNormalizer()

        assertEquals("cafe bar", normalizer.sanitize("  Café, Bar! "))
    }

    @Test
    fun `calculates levenshtein distance for common typing errors`() {
        val normalizer = CategoryNormalizer()

        assertEquals(1, normalizer.levenshtein("panadria", "panaderia"))
        assertEquals(1, normalizer.levenshtein("verduleris", "verduleria"))
    }

    @Test
    fun `classifies alias and fuzzy category input`() {
        val normalizer = CategoryNormalizer(AliasRepository())

        val alias = normalizer.normalize("Café", null)
        val fuzzy = normalizer.normalize(null, "panadria")

        assertEquals("cafeteria", alias.slug)
        assertTrue(alias.classified)
        assertEquals("panaderia", fuzzy.slug)
        assertTrue(fuzzy.classified)
    }

    @Test
    fun `marks unmatched free text as unclassified`() {
        val normalized = CategoryNormalizer(AliasRepository()).normalize(null, "reparacion de drones")

        assertEquals("other", normalized.slug)
        assertFalse(normalized.classified)
        assertEquals("reparacion de drones", normalized.rawInput)
    }
}

private class AliasRepository : CategoryAliasRepository {
    override fun categoryAliases() = mapOf("cafe" to "cafeteria", "panaderia" to "panaderia")
}
