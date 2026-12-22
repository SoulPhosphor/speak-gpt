package org.teslasoft.assistant.preferences.memory

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.preferences.models.ModelIdentity
import org.teslasoft.assistant.preferences.models.ModelIdentityCodec

@RunWith(AndroidJUnit4::class)
class RuleBooksTest {
    @Test fun overlappingBooksEditRestoreAndCleanup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = MemoryStore.newId("test_books_")
        val store = MemoryStore.openForTest(context, name, "test-password".toByteArray())
        try {
            val books = store.ruleBooks
            val target = ModelIdentity("endpoint", "model")
            val ids = List(2) { books.save(null, "Book $it", listOf("Example")) }
            val rule = ModelRuleRecord(
                ruleId = MemoryStore.newId("mr_"), text = "Use short sentences",
                modelStringsJson = "[]", modelTargetsJson = "[]", status = "active",
                sourceModelString = null, createdAt = MemoryStore.nowIso(), updatedAt = null
            )
            books.saveRule(rule, emptyList(), ids.first())
            fun matches() = store.getActiveModelRulesForModel("endpoint", "model")
            assertTrue(matches().isEmpty())
            ids.forEach {
                books.add(it, listOf(rule.ruleId))
                books.assign(it, listOf(target))
            }
            assertEquals(listOf(rule.ruleId), matches().map { it.ruleId })
            val edited = rule.copy(text = "Keep sentences short",
                modelTargetsJson = ModelIdentityCodec.encode(listOf(target)))
            books.saveRule(edited, emptyList(), null)
            assertEquals(edited.text, matches().single().text)
            assertTrue(store.getActiveModelRulesForModel("other", "model").isEmpty())
            val group = MemoryPortableGroup.MODEL_RULES
            val backup = store.exportPortableRows(group)
            books.delete(ids.first())
            assertTrue(store.replacePortableRows(group, backup))
            assertEquals(2, books.all().count { rule.ruleId in it.members })
            store.removeModelTargets(setOf(target))
            assertTrue(matches().isEmpty())
            assertTrue(books.all().all { it.models.isEmpty() })
            books.remove(ids.first(), rule.ruleId)
            books.delete(ids.last())
            assertEquals(edited.text, store.getModelRule(rule.ruleId)?.text)
            assertTrue(books.all().none { rule.ruleId in it.members })
        } finally {
            store.close()
            context.deleteDatabase(name)
        }
    }
}
