package org.teslasoft.assistant.preferences.backup.portable

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsPortableCodecTest {
    @Test
    fun indexAndRestoreChoicesRoundTripIncludingExplicitFalseValues() {
        val data = emptyData().copy(
            indexConversations = false,
            chatRestoreOptions = ChatMergePlanner.Options(alwaysUseNewer = false, keepBothWhenOlderHasMore = true)
        )
        val parsed = AppSettingsPortableCodec.parse(AppSettingsPortableCodec.encode(data))
            as AppSettingsPortableCodec.Result.Ok
        // JSON objects may reorder their keys when read back. Compare the
        // saved-source content structurally and every other field exactly.
        assertEquals(JsonParser.parseString(data.savedTtsSourcesJson),
            JsonParser.parseString(parsed.data.savedTtsSourcesJson))
        assertEquals(data.copy(savedTtsSourcesJson = parsed.data.savedTtsSourcesJson), parsed.data)
        assertEquals(3L, parsed.data.recordCount)
    }

    @Test
    fun olderBackupsKeepTheNewChoicesAbsent() {
        val older = org.json.JSONObject(AppSettingsPortableCodec.encode(emptyData()))
            .apply { remove("manual_tts_voices") }.toString()
        val parsed = AppSettingsPortableCodec.parse(older) as AppSettingsPortableCodec.Result.Ok
        assertEquals(null, parsed.data.indexConversations)
        assertEquals(null, parsed.data.chatRestoreOptions)
        assertEquals(0L, parsed.data.recordCount)
    }

    @Test
    fun malformedNewChoicesAreRejectedRatherThanCoercedOrIgnored() {
        val base = AppSettingsPortableCodec.encode(emptyData())
        for (bad in listOf("true", 1, org.json.JSONObject.NULL)) {
            val json = org.json.JSONObject(base).put("index_conversations", bad).toString()
            assertTrue(AppSettingsPortableCodec.parse(json) is AppSettingsPortableCodec.Result.Invalid)
        }
        for (choices in listOf(
            """{"always_use_newer_chats":"true","keep_both_when_older_has_more_messages":false}""",
            """{"always_use_newer_chats":true}""",
            """{"always_use_newer_chats":true,"keep_both_when_older_has_more_messages":false,"runtime_status":"stopped"}"""
        )) {
            val json = org.json.JSONObject(base).put("chat_restore_options", org.json.JSONObject(choices)).toString()
            assertTrue(AppSettingsPortableCodec.parse(json) is AppSettingsPortableCodec.Result.Invalid)
        }
    }

    @Test
    fun roundTripPreservesDetailedSettingsAndSavedSpeechSources() {
        val data = AppSettingsPortableData(
            globalSettings = mapOf(
                "summarizer_slot_prompt_0" to PortableSettingValue("string", "custom summary"),
                "memory_assistant_temperature" to PortableSettingValue("float", 0.65f),
                "whisper_decoder_mode" to PortableSettingValue("string", "beam"),
                "whisper_beam_size" to PortableSettingValue("int", 5),
                "vad_hysteresis_enabled" to PortableSettingValue("boolean", true),
                "diagnostic_categories" to PortableSettingValue("string_set", setOf("speech", "memory"))
            ),
            defaultSettings = mapOf(
                "tts_engine" to PortableSettingValue("string", "openai"),
                "openai_voice" to PortableSettingValue("string", "alloy")
            ),
            storageOptions = mapOf(
                "backup.auto_frequency" to PortableSettingValue("string", "weekly")
            ),
            savedTtsSourcesJson = """{"version":1,"entries":[{"id":"tts-1","endpointId":"endpoint-1","modelId":"tts-model","routing":{"mode":"only","selectedProvider":"provider-1","providerOrder":["provider-1"],"allowFallbacks":false}}]}""",
            logitBiasCatalog = mapOf(
                "configs" to PortableSettingValue("string", """[{"label":"Names","id":"lb-1"}]""")
            ),
            logitBiasConfigs = mapOf(
                "lb-1" to mapOf("entry_tokenId" to PortableSettingValue("int", 42))
            )
        )

        val parsed = AppSettingsPortableCodec.parse(AppSettingsPortableCodec.encode(data))

        assertTrue(parsed is AppSettingsPortableCodec.Result.Ok)
        parsed as AppSettingsPortableCodec.Result.Ok
        assertEquals(5, parsed.data.globalSettings["whisper_beam_size"]?.value)
        assertEquals(setOf("speech", "memory"), parsed.data.globalSettings["diagnostic_categories"]?.value)
        assertEquals(1, org.json.JSONObject(parsed.data.savedTtsSourcesJson).getJSONArray("entries").length())
    }

    @Test
    fun forbiddenCredentialKeyCannotBeEncodedOrParsed() {
        val unsafe = emptyData().copy(
            globalSettings = mapOf("custom_api_key" to PortableSettingValue("string", "secret"))
        )
        assertTrue(runCatching { AppSettingsPortableCodec.encode(unsafe) }.isFailure)

        val smuggled = AppSettingsPortableCodec.encode(emptyData()).replace(
            "\"global_settings\":[]",
            "\"global_settings\":[{\"key\":\"oauth_access_token\",\"type\":\"string\",\"value\":\"secret\"}]"
        )
        assertTrue(AppSettingsPortableCodec.parse(smuggled) is AppSettingsPortableCodec.Result.Invalid)
    }

    @Test
    fun deviceSpecificStorageKeysAndMalformedSpeechRoutingAreRejected() {
        val deviceSpecific = emptyData().copy(
            storageOptions = mapOf(
                "backup.auto_folder_uri" to PortableSettingValue("string", "content://device")
            )
        )
        assertTrue(runCatching { AppSettingsPortableCodec.encode(deviceSpecific) }.isFailure)

        val invalidRouting = emptyData().copy(
            savedTtsSourcesJson = """{"version":1,"entries":[{"id":"tts-1","endpointId":"e","modelId":"m","routing":{"mode":"only","selectedProvider":"","providerOrder":[],"allowFallbacks":true}}]}"""
        )
        assertTrue(runCatching { AppSettingsPortableCodec.encode(invalidRouting) }.isFailure)
    }

    @Test
    fun aPinnedSpeechSourceIsBackedUpAndAMalformedPinIsRejected() {
        fun data(extra: String) = emptyData().copy(savedTtsSourcesJson =
            "{\"version\":1,\"entries\":[{\"id\":\"tts-1\",\"endpointId\":\"e\",\"modelId\":\"m\",$extra" +
                "\"routing\":{\"mode\":\"automatic\",\"selectedProvider\":\"\",\"providerOrder\":[],\"allowFallbacks\":true}}]}")
        val parsed = AppSettingsPortableCodec.parse(AppSettingsPortableCodec.encode(data("\"pinned\":true,")))
            as AppSettingsPortableCodec.Result.Ok
        assertTrue(org.json.JSONObject(parsed.data.savedTtsSourcesJson).getJSONArray("entries")
            .getJSONObject(0).getBoolean("pinned"))
        assertTrue(runCatching { AppSettingsPortableCodec.encode(data("")) }.isSuccess)
        assertTrue(runCatching { AppSettingsPortableCodec.encode(data("\"pinned\":\"true\",")) }.isFailure)
        assertTrue(runCatching { AppSettingsPortableCodec.encode(data("\"unknown\":true,")) }.isFailure)
    }

    @Test
    fun emptyDefaultSettingsCategoryIsExplicitlyRepresentable() {
        val encoded = AppSettingsPortableCodec.encode(emptyData())
        val parsed = AppSettingsPortableCodec.parse(encoded)
        assertTrue(parsed is AppSettingsPortableCodec.Result.Ok)
        assertEquals(0L, (parsed as AppSettingsPortableCodec.Result.Ok).data.recordCount)
    }

    private fun emptyData() = AppSettingsPortableData(
        emptyMap(),
        emptyMap(),
        emptyMap(),
        """{"version":1,"entries":[]}""",
        emptyMap(),
        emptyMap()
    )
}
