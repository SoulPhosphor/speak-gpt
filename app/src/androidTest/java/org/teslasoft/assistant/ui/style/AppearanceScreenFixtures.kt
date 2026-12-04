package org.teslasoft.assistant.ui.style

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.TextView
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.preferences.memory.*
import org.teslasoft.assistant.providers.ProviderEndpointInfo
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64

/** Synthetic data only. Both APKs receive the identical fixtures. */
internal object AppearanceScreenFixtures {
    private const val DATE = "2026-01-01T00:00:00Z"
    private const val ACTIVE = "m-00000000-0000-4000-8000-000000000001"
    private const val DRAFT = "m-00000000-0000-4000-8000-000000000002"
    private lateinit var sourceImage: File

    fun seed(context: Context) {
        val store = MemoryStore.getInstance(context)
        store.writableDatabase
        store.insertCompanion(CompanionRecord(
            "appearance-companion", "Example Companion", "Example description.",
            "Example relationship note.", "full", "[]", null, null, null,
            "[]", DATE, "active", emptyList()
        ))
        store.upsertWorld(WorldRecord(
            worldId = "appearance-world", name = "Example World", premise = "", rules = null,
            cosmology = "Example cosmology.", premiseVibe = "Example setting.",
            magicRules = "Example rules.", companionIdsJson = "[]", status = "active", createdAt = DATE
        ))
        store.upsertRoleplayCharacter(RoleplayCharacterRecord(
            "appearance-character", "Example Character", "user", "", null, "[]", "active", DATE,
            species = "Example Species", charClass = "Explorer", corePersonality = "Steady",
            physicalDescription = "Example description.", goalsDrives = "Explore the example setting."
        ))
        store.upsertCampaign(CampaignRecord(
            "appearance-campaign", "Example Campaign", "appearance-world", "appearance-character",
            "appearance-companion", "active", null, DATE,
            questAnchor = "Explore the example region.", activeScene = "At the entrance."
        ))
        store.upsertUserPersona(UserPersonaRecord(
            "appearance-user", "Example Persona", "Example presentation.", "active", DATE,
            shortDescription = "Example subtitle.", displayName = "Example Display Name"
        ))
        for ((id, status) in listOf(ACTIVE to "active", DRAFT to "draft")) {
            store.insertMemory(MemoryRecord(
                memoryId = id, scope = "global", content = "Example memory text for the appearance fixture.",
                embeddingText = null, tagsJson = "[]", importance = 0,
                worldIds = emptyList(), roleplayCharacterIds = emptyList(), campaignIds = emptyList(),
                projectIds = emptyList(), protectionJson = null, modeHintsJson = "[]",
                createdAt = DATE, updatedAt = null, status = status, supersedes = null,
                companionIds = emptyList(), entityRefs = emptyList(), changeLog = emptyList(),
                origin = if (status == "draft") "archivist" else "user", title = "Example Memory"
            ))
        }
        ApiEndpointPreferences.getApiEndpointPreferences(context).setApiEndpoint(
            context, ApiEndpointObject("Example Endpoint", "http://127.0.0.1", "", id = "appearance-endpoint")
        )
        val pattern = Bitmap.createBitmap(128, 96, Bitmap.Config.ARGB_8888)
        for (y in 0 until pattern.height) for (x in 0 until pattern.width) {
            pattern.setPixel(x, y, if ((x / 8 + y / 8) % 2 == 0)
                0xff81a1c1.toInt() else 0xffd08770.toInt())
        }
        val bytes = ByteArrayOutputStream().use {
            check(pattern.compress(Bitmap.CompressFormat.PNG, 100, it))
            it.toByteArray()
        }
        pattern.recycle()
        sourceImage = File(context.filesDir, "appearance-source.png").apply { writeBytes(bytes) }
        context.getSharedPreferences("tmp", Context.MODE_PRIVATE).edit()
            .putString("tmp", "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes)).commit()
    }

    fun prepareIntent(id: String, intent: Intent) {
        if (id == "ProfileImageFramingActivity") {
            intent.putExtra("source_uri", Uri.fromFile(sourceImage).toString())
        }
        if (id == "ActiveMemoriesActivity") {
            intent.putExtra("active_memory_attribution", ActiveMemoryAttribution.encode(listOf(
                ActiveMemoryReference(ActiveMemoryReference.SOURCE_MEMORY, ACTIVE,
                    "Example Memory", "Example memory text for the appearance fixture.")
            )))
        }
        if (id == "EditUserPersonaActivity") {
            intent.putExtra("personaId", "appearance-user")
                .putExtra("name", "Example Persona")
                .putExtra("presentation", "Example presentation.")
                .putExtra("shortDescription", "Example subtitle.")
                .putExtra("displayName", "Example Display Name")
        }
    }

    fun bind(id: String, activity: Activity) {
        if (id == "AboutActivity") {
            // Commit stamps are data, not appearance. Give both APKs the same text.
            activity.findViewById<TextView>(R.id.app_ver)?.text =
                "App Version 4.38 Beta\nBuild Appearance Fixture"
        }
        if (id == "ChooseProviderActivity") bindProviderChart(activity)
    }

    private fun bindProviderChart(activity: Activity) {
        val endpoints = listOf(
            ProviderEndpointInfo("Example Alpha", "alpha", "fp16", 0.000001, 0.000002,
                0.0000005, null, 0.75, 35.0, 99.8, true, true, true),
            ProviderEndpointInfo("Example Beta", "beta", null, null, null,
                null, null, null, null, null, null, null, null)
        )
        set(activity, "providerEndpoints", endpoints)
        set(activity, "availableSlugs", setOf("alpha", "beta"))
        set(activity, "selectedModel", "Example Model")
        set(activity, "selectedRoutingType", FavoriteModelObject.ROUTING_PREFERRED)
        set(activity, "favorites", listOf("alpha"))
        set(activity, "showProviderMenu", true)
        @Suppress("UNCHECKED_CAST")
        (field(activity, "orderList").get(activity) as MutableList<String>).apply {
            clear()
            add("alpha")
            add("unavailable")
        }
        @Suppress("UNCHECKED_CAST")
        (field(activity, "displayNames").get(activity) as MutableMap<String, String>).putAll(
            mapOf("alpha" to "Example Alpha", "beta" to "Example Beta", "unavailable" to "Unavailable Example")
        )
        invoke(activity, "setupDropdowns")
        invoke(activity, "updateModelBox")
        invoke(activity, "updateModeViews")
        invoke(activity, "renderChart")
    }

    fun providerScroll(activity: Activity): android.widget.HorizontalScrollView =
        field(activity, "chartScroll").get(activity) as android.widget.HorizontalScrollView

    private fun set(activity: Activity, name: String, value: Any) {
        field(activity, name).set(activity, value)
    }
    private fun field(activity: Activity, name: String): java.lang.reflect.Field =
        activity.javaClass.getDeclaredField(name).apply { isAccessible = true }
    private fun invoke(activity: Activity, name: String) {
        activity.javaClass.getDeclaredMethod(name).apply { isAccessible = true }.invoke(activity)
    }
}
