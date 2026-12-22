package org.teslasoft.assistant.preferences.memory

import org.junit.Assert.*
import org.junit.Test

class RulePolicyTest {
    @Test fun threeWordsExcludePunctuation() {
        assertFalse(RulePolicy.hasThreeWords("   "))
        assertFalse(RulePolicy.hasThreeWords("Two words !!!"))
        assertTrue(RulePolicy.hasThreeWords("One\ntwo\tthree."))
    }

    @Test fun emptyRequiresBothAssociationsToBeMissing() {
        for (book in listOf(false, true)) for (model in listOf(false, true)) {
            val empty = RulePolicy.empty(book, model)
            assertEquals(!book && !model, empty)
            fun accepts(status: String) = RulePolicy.matches(
                status, empty, emptySet(), emptySet(), emptySet(), emptySet())
            assertEquals(empty, accepts("empty"))
            assertEquals(!empty, accepts("active"))
            assertTrue(accepts("all"))
        }
    }

    @Test fun matchesAnyWithinEachFilterAndRequiresBothFilters() {
        fun accepts(model: String, tag: String) = RulePolicy.matches("all", false,
            setOf(model), setOf(tag), setOf("a", "b"), setOf("first", "second"))
        assertTrue(accepts("b", "first"))
        assertFalse(accepts("c", "first"))
        assertFalse(accepts("b", "third"))
    }
}
