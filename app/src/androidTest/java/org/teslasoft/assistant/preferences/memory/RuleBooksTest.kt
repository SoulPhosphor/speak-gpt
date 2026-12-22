package org.teslasoft.assistant.preferences.memory

import org.teslasoft.assistant.ui.activities.memory.RuleEditorSave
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

/** Fixtures start from the current schema. Remove child rows before their parent table. */
internal fun net.zetetic.database.sqlcipher.SQLiteDatabase.removeRuleBooksForUpgradeTest(): Int {
    val current = version
    execSQL("DROP TABLE rule_book_members")
    execSQL("DROP TABLE rule_books")
    return current
}

@RunWith(AndroidJUnit4::class)
class RuleBooksTest {
    private fun awaitEditor(scenario: ActivityScenario<ModelRuleEditorActivity>) {
        val deadline = android.os.SystemClock.elapsedRealtime() + 10000
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            var ready = false
            scenario.onActivity { ready = it.findViewById<View>(R.id.btn_rule_save).isEnabled }
            if (ready) return
            android.os.SystemClock.sleep(50)
        }
        fail("Book editor did not finish loading")
    }

    @Test fun inFlightSaveSurvivesRotationAndRejectsDuplicateWrites() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = android.content.Intent(context, ModelRuleEditorActivity::class.java).putExtra("metadata", true)
        val release = java.util.concurrent.CountDownLatch(1)
        val writes = java.util.concurrent.atomic.AtomicInteger()
        val delivered = java.util.concurrent.CountDownLatch(1)
        ActivityScenario.launch<ModelRuleEditorActivity>(intent).use { scenario ->
            awaitEditor(scenario)
            try {
                scenario.onActivity { editor ->
                    androidx.lifecycle.ViewModelProvider(editor)[RuleEditorSave::class.java].submit {
                        writes.incrementAndGet()
                        check(release.await(30, java.util.concurrent.TimeUnit.SECONDS))
                        error("test write stopped")
                    }
                }
                scenario.recreate()
                scenario.onActivity { editor ->
                    val save = androidx.lifecycle.ViewModelProvider(editor)[RuleEditorSave::class.java]
                    assertTrue(save.pending)
                    assertFalse(editor.findViewById<View>(R.id.btn_rule_save).isEnabled)
                    save.submit { writes.incrementAndGet(); "duplicate" }
                    save.completion.observe(editor) {
                        if (!save.pending) delivered.countDown()
                    }
                }
            } finally {
                release.countDown()
            }
            assertTrue(delivered.await(10, java.util.concurrent.TimeUnit.SECONDS))
            assertEquals(1, writes.get())
        }
    }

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
            awaitEditor(scenario)
            scenario.onActivity { activity ->
                assertEquals(View.GONE, activity.findViewById<View>(R.id.rule_models_group).visibility)
                assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.rule_tags_group).visibility)
                activity.findViewById<EditText>(R.id.field_rule_text).setText("Gemini Corrections")
                activity.findViewById<EditText>(R.id.field_tag_input).setText("Style")
                activity.findViewById<View>(R.id.btn_add_tag).performClick()
            }
            scenario.recreate()
            awaitEditor(scenario)
            scenario.onActivity { activity ->
                assertEquals("Gemini Corrections", activity.findViewById<EditText>(R.id.field_rule_text).text.toString())
                assertEquals(1, activity.findViewById<android.view.ViewGroup>(R.id.chips_tags).childCount)
            }
        }
    }

    @Test fun version41UpgradePreservesRulesAndClearsLegacyDraftTargets() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = MemoryStore.newId("test_books_upgrade_")
        fun open() = MemoryStore.openForTest(context, name, "upgrade-key".toByteArray())
        try {
            val before = open()
            try {
                val db = before.writableDatabase
                db.removeRuleBooksForUpgradeTest()
                for (status in listOf("active", "draft")) {
                    db.execSQL("INSERT INTO model_rules(rule_id,text,status,model_targets_json,created_at) VALUES(?,?,?,?,?)",
                        arrayOf(status, "Preserve this rule", status,
                            ModelIdentityCodec.encode(listOf(ModelIdentity("endpoint", "model"))), MemoryStore.nowIso()))
                }
                db.version = 41
            } finally {
                before.close()
            }
            val after = open()
            try {
                assertTrue(after.ruleBooks.all().isEmpty())
                assertEquals("Preserve this rule", after.getModelRule("draft")?.text)
                assertEquals("[]", after.getModelRule("draft")?.modelTargetsJson)
                fun matching() = after.getActiveModelRulesForModel("endpoint", "model").map { it.ruleId }.toSet()
                assertEquals(setOf("active"), matching())
                val book = after.ruleBooks.save(null, "Corrections", emptyList())
                after.ruleBooks.assign(book, listOf(ModelIdentity("endpoint", "model")))
                after.ruleBooks.add(book, listOf("draft"))
                assertEquals(setOf("active", "draft"), matching())
            } finally {
                after.close()
            }
        } finally {
            context.deleteDatabase(name)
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
            store.upsertModelRule(rule.copy(status = "draft"))
            assertEquals("active", store.getModelRule(rule.ruleId)?.status)
            books.add(ids.first(), listOf(rule.ruleId))
            fun matches() = store.getActiveModelRulesForModel("endpoint", "model")
            assertTrue(matches().isEmpty())
            ids.forEach {
                books.add(it, listOf(rule.ruleId))
                books.assign(it, listOf(target))
            }
            assertEquals(listOf(rule.ruleId), matches().map { it.ruleId })
            val edited = rule.copy(text = "Keep sentences short",
                modelTargetsJson = ModelIdentityCodec.encode(listOf(target)))
            books.saveRule(edited, emptyList(), null, listOf("Style", "style"))
            assertEquals("Style", store.getTagsForRule(rule.ruleId).single().name)
            assertEquals(edited.text, matches().single().text)
            assertTrue(store.getActiveModelRulesForModel("other", "model").isEmpty())
            val group = MemoryPortableGroup.MODEL_RULES
            val serialized = MemoryPortableRowFormat.toJson(group, store.exportPortableRows(group))
            val backup = requireNotNull(MemoryPortableRowFormat.parse(serialized, group))
            books.delete(ids.first())
            assertTrue(store.replacePortableRows(group, backup))
            assertEquals("Style", store.getTagsForRule(rule.ruleId).single().name)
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
