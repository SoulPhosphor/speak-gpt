package org.teslasoft.assistant.preferences.backup.portable

import android.app.Application
import android.content.Context
import java.io.StringWriter
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.ChatStorageHealth.ReadState
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.chatstore.ChatSource
import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation
import org.teslasoft.assistant.util.summarizer.ChatOutline
import org.teslasoft.assistant.util.summarizer.ChatOutlines

@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
class ChatsArtifactCaptureTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val chatId = "3f2504e0-4f89-41d3-9a0c-0305e82c3301"
    private fun settings() = SecurePrefs.get(context, "settings.$chatId")

    private class Source(private val id: String, val duringRead: () -> Unit = {}) : ChatSource {
        val messages = mutableListOf("first")
        override fun readList() = ChatSource.ListRead(ReadState.OK, listOf(ChatSource.ChatEntry(
            id, JSONObject().put("id", id).put("name", "Ongoing").toString()
        )))
        override fun readHistory(chatId: String, detectedDuring: DamagedChatOperation,
            action: (ChatSource.Message) -> Boolean): ReadState {
            assertTrue(Thread.holdsLock(ChatPreferences.CHAT_LIST_LOCK))
            duringRead()
            for (text in messages.toList()) {
                val json = JSONObject().put("message", text).put("isBot", false).toString()
                if (!action(object : ChatSource.Message(null, false) {
                    override val payloadJson = json
                    override fun copyPayloadTo(out: Appendable) { out.append(json) }
                })) break
            }
            return ReadState.OK
        }
        override fun readChatValues(chatId: String) = ChatSource.ValuesRead(ReadState.OK, emptyMap())
        override fun readListValues() = ChatSource.ValuesRead(ReadState.OK, emptyMap())
        override fun readChatValue(chatId: String, key: String): Any? = null
        override fun changeToken(chatId: String) = messages.toString()
    }

    @Test fun ongoingChatCanSaveBeforeAndAfterItsCaptureWithoutInvalidatingTheBackup() {
        val beforeRun = requireNotNull(PortableBackupMutationTokens.read(context))
        val source = Source(chatId)
        source.messages.add("saved while other categories were captured")
        val out = StringWriter()
        assertTrue(ChatsArtifactWriter.write(context, source, out) is ChatsArtifactWriter.Result.Ok)
        source.messages.add("saved after chat capture")
        settings().edit().putString("chat_outline_tags", "newer tags").commit()
        val afterRun = requireNotNull(PortableBackupMutationTokens.read(context))
        assertEquals(PortableBackupCaptureStability.Decision.STABLE,
            PortableBackupCaptureStability.decide(beforeRun, afterRun, 1))
        val messages = JSONObject(out.toString()).getJSONArray("chats").getJSONObject(0).getJSONArray("messages")
        assertEquals(2, messages.length())
        assertEquals("saved while other categories were captured", messages.getJSONObject(1).getString("message"))
    }

    @Test fun settingsChangedDuringChatCaptureRefuseTheArtifact() {
        settings().edit().putString("chat_outline_tags", "before").commit()
        val source = Source(chatId) {
            settings().edit().putString("chat_outline_tags", "after").commit()
        }
        assertEquals(ChatsArtifactWriter.Result.SourceChanged,
            ChatsArtifactWriter.write(context, source, StringWriter()))
    }

    @Test fun credentialChangeDuringChatCaptureDoesNotRefuseTheArtifact() {
        val source = Source(chatId) { settings().edit().putString("api_key", "changed").commit() }
        assertTrue(ChatsArtifactWriter.write(context, source, StringWriter()) is ChatsArtifactWriter.Result.Ok)
    }

    @Test fun allOutlineTabsTagsAndCompactionStateReachTheRestorePlan() {
        val outlines = ChatOutlines.toJson(listOf(
            ChatOutline("# First outline", "Custom Name", "prompt-1", true),
            ChatOutline("# Second outline", "Timeline", "prompt-2", false)
        ))
        val expected = mapOf(
            "chat_outlines" to outlines,
            "chat_outline_tags" to "Wolf, Writing",
            "summary_sections" to "[]",
            "compaction_versions" to "[]",
            "summarizer_summary" to "Earlier events"
        )
        val edit = settings().edit().putString("api_key", "must not travel")
        expected.forEach { (key, value) -> edit.putString(key, value) }
        edit.commit()
        val out = StringWriter()
        assertTrue(ChatsArtifactWriter.write(context, Source(chatId), out) is ChatsArtifactWriter.Result.Ok)
        val scanned = ChatsArtifactScanner.scan(out.toString().reader())
        assertTrue(scanned is ChatsArtifactScanner.Result.Ok)
        val parsed = PortableChatRestorePlan.parse(out.toString())
        assertTrue(parsed is PortableChatRestorePlan.Result.Ok)
        val restored = (parsed as PortableChatRestorePlan.Result.Ok).plan.chats.single().settings
            .associate { it.key to it.value }
        expected.forEach { (key, value) -> assertEquals(key, value, restored[key]) }
        assertFalse(restored.containsKey("api_key"))
        assertEquals(2, JSONArray(restored.getValue("chat_outlines") as String).length())
    }
}
