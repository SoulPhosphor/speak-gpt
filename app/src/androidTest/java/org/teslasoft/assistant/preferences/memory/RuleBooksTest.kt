package org.teslasoft.assistant.preferences.memory

import android.content.Context
import android.view.View
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import org.teslasoft.assistant.R
import org.teslasoft.assistant.ui.activities.memory.ModelRulesActivity
import org.teslasoft.assistant.ui.activities.memory.ModelRuleEditorActivity
import org.teslasoft.assistant.ui.activities.memory.MemoryFilterPanelActivity
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.preferences.models.ModelIdentity
import org.teslasoft.assistant.preferences.models.ModelIdentityCodec

@RunWith(AndroidJUnit4::class)
class RuleBooksTest {
    @Test fun rulesAndBookControlsInflate() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ActivityScenario.launch(ModelRulesActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.search_bar).visibility)
                assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.btn_filter).visibility)
                activity.layoutInflater.inflate(R.layout.view_model_rule_row, null)
            }
        }
        val directory = android.content.Intent(context, ModelRulesActivity::class.java).putExtra("books", true)
        ActivityScenario.launch<ModelRulesActivity>(directory).use { scenario ->
            scenario.onActivity { activity ->
                val search = activity.findViewById<View>(R.id.search_bar)
                assertEquals(View.GONE, search.visibility)
                activity.findViewById<View>(R.id.btn_search_toggle).performClick()
                assertEquals(View.VISIBLE, search.visibility)
            }
        }
        val drawer = android.content.Intent(context, MemoryFilterPanelActivity::class.java).putExtra("rules", true)
        ActivityScenario.launch<MemoryFilterPanelActivity>(drawer).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(4, activity.findViewById<android.view.ViewGroup>(R.id.sections).childCount)
                assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.rule_apply).visibility)
            }
        }
        val book = android.content.Intent(context, ModelRuleEditorActivity::class.java).putExtra("metadata", true)
        ActivityScenario.launch<ModelRuleEditorActivity>(book).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(View.GONE, activity.findViewById<View>(R.id.rule_models_group).visibility)
                assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.rule_tags_group).visibility)
                assertNotNull(activity.findViewById<EditText>(R.id.field_rule_text))
            }
        }
    }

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
            val serialized = MemoryPortableRowFormat.toJson(group, store.exportPortableRows(group))
            val backup = requireNotNull(MemoryPortableRowFormat.parse(serialized, group))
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
