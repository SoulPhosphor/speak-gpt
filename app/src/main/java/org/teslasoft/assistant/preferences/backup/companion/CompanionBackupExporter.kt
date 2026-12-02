/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 **************************************************************************/

package org.teslasoft.assistant.preferences.backup.companion

import android.content.Context
import org.teslasoft.assistant.preferences.ActivationPromptPreferences
import org.teslasoft.assistant.preferences.PersonaPreferences
import org.teslasoft.assistant.preferences.SystemPromptsPreferences
import org.teslasoft.assistant.preferences.backup.BackupType
import org.teslasoft.assistant.preferences.backup.DatabaseHealthState
import org.teslasoft.assistant.preferences.dto.CompanionPromptVariant
import org.teslasoft.assistant.preferences.dto.PersonaObject
import org.teslasoft.assistant.preferences.backup.portable.PortablePromptVariant
import org.teslasoft.assistant.preferences.backup.portable.PortablePromptVariantRules
import org.teslasoft.assistant.preferences.backup.portable.ProfileImagePortableBackup
import org.teslasoft.assistant.preferences.lorebook.LoreBookStore
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.profileimages.ProfileImageStore
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Export half of the Companion & Roleplay Backup
 * (companion-roleplay-backup-plan.md §5): collects every §2 record set,
 * builds the `backup.json` manifest, and writes the ZIP — manifest plus the
 * referenced `profile_<hash>.jpg` files — into a caller-provided staging
 * file. The caller copies the staged archive to the user-chosen destination
 * and verifies it there.
 *
 * Lorebook CONTENT is never read; only the linked books' names are captured,
 * at this moment, purely so a later restore report can name a missing
 * lorebook. A referenced image whose file is missing on this device is
 * simply absent from the archive — the reference itself is still carried.
 */
object CompanionBackupExporter {

    /** Preference-backed records, shared by export and capture change detection. */
    internal data class PreferenceRecords(
        val personas: List<PersonaObject>,
        val activationPrompts: List<ActivationPromptEntry>,
        val systemPrompts: List<SystemPromptEntry>,
        val selectedSystemPromptId: String
    )

    internal fun capturePreferences(context: Context): PreferenceRecords {
        val app = context.applicationContext
        val system = SystemPromptsPreferences.getSystemPromptsPreferences(app)
        return PreferenceRecords(
            PersonaPreferences.getPersonaPreferences(app).getPersonasList().sortedBy { it.id },
            ActivationPromptPreferences.getActivationPromptPreferences(app)
                .getActivationPromptsList().sortedBy { it.id }
                .map { ActivationPromptEntry(it.id, it.label, it.prompt) },
            system.getSystemPrompts().map { SystemPromptEntry(it.id, it.title, it.body) },
            system.getSelectedId()
        )
    }

    sealed class BuildResult {
        data class Ok(val manifest: CompanionBackupManifest) : BuildResult()

        /** The companion memory database exists but is unavailable (confirmed
         *  damage, pending repair) — exporting would silently drop the user's
         *  roleplay structure, so the export refuses instead. */
        object MemoryUnavailable : BuildResult()

        /** Lorebook links exist but the lorebook database cannot be read, so
         *  their names cannot be captured. Names are load-bearing: the restore
         *  report names removed connections and NEVER shows an internal id
         *  (owner ruling, August 5 2026), so exporting nameless links — or
         *  silently dropping links whose books actually exist — is not
         *  allowed. The export refuses instead. */
        object LorebookUnavailable : BuildResult()

        /** A profile picture assigned to an included record is missing on this
         *  device, or its file no longer matches its stored identity hash.
         *  Only backup CREATION asks for this check ([validateAssignedImages]):
         *  publishing an archive that silently omits an assigned picture would
         *  produce a falsely-complete recovery backup (BR-07). Restore-time
         *  current-state snapshots do not ask for it, so an already-dangling
         *  reference on the device never blocks a restore or its rollback. */
        object ProfileImageUnavailable : BuildResult()
    }

    /**
     * Collects all §2 data and writes the complete ZIP to [staged]
     * (overwritten if present). Throws on I/O failure — the caller surfaces
     * the approved save-failure dialog.
     *
     * [validateAssignedImages] is set by backup-creation callers only. When
     * set, every referenced profile picture must resolve to a readable file
     * whose content hash matches its identity; otherwise the export refuses
     * with [BuildResult.ProfileImageUnavailable] and writes nothing. Callers
     * that snapshot the current state for restore rollback leave it false and
     * keep the tolerant behavior (a missing file is carried as a reference
     * only), so a pre-existing dangling reference cannot block a restore.
     */
    fun buildBackupZip(
        context: Context,
        staged: File,
        validateAssignedImages: Boolean = false
    ): BuildResult {
        val appContext = context.applicationContext

        val preferences = capturePreferences(appContext)
        val personas = preferences.personas

        val roleplayTables: Map<String, List<Map<String, Any?>>> =
            if (MemoryStore.isProvisioned(appContext)) {
                if (DatabaseHealthState.isDegraded(appContext, BackupType.MEMORY)) {
                    return BuildResult.MemoryUnavailable
                }
                MemoryStore.getInstance(appContext).exportRoleplayTables()
            } else {
                // Memory store never opted into: the roleplay section exports
                // empty and the rest of the backup still works (§3).
                CompanionBackupFormat.ROLEPLAY_TABLES.associateWith { emptyList() }
            }

        val lorebookNames = captureLorebookNames(appContext, personas)
            ?: return BuildResult.LorebookUnavailable

        val profiles = profileEntries(personas, lorebookNames)

        val imageStore = ProfileImageStore.getInstance(appContext)
        val referencedHashes = collectImageHashes(profiles, roleplayTables)
        val imageFiles = LinkedHashMap<String, File>()
        for (hash in referencedHashes) {
            val file = imageStore.imageFile(hash)
            if (file == null) {
                // Backup creation must not publish an archive that silently
                // omits an assigned picture; a restore snapshot tolerates it.
                if (validateAssignedImages) return BuildResult.ProfileImageUnavailable
                continue // missing: carried as reference only
            }
            if (validateAssignedImages && !ProfileImagePortableBackup.isValidAsset(file, hash)) {
                return BuildResult.ProfileImageUnavailable
            }
            imageFiles[hash] = file
        }

        val manifest = CompanionBackupManifest(
            formatVersion = CompanionBackupFormat.FORMAT_VERSION,
            appVersion = appVersion(appContext),
            exportedAt = MemoryStore.nowIso(),
            companionProfiles = profiles,
            activationPrompts = preferences.activationPrompts,
            systemPrompts = preferences.systemPrompts,
            selectedSystemPromptId = preferences.selectedSystemPromptId,
            roleplayTables = roleplayTables,
            images = imageFiles.keys.map {
                CompanionBackupImage(it, CompanionBackupFormat.imageEntryName(it))
            }
        )

        writeZip(staged, manifest, imageFiles)
        return BuildResult.Ok(manifest)
    }

    /**
     * Maps live companions to archive entries. Pure: nothing is written back
     * to the companion store.
     *
     * Every lorebook link carried by the backup carries its name (the
     * restore report names removed connections — never an internal id).
     * A link whose book no longer exists on THIS device has no name and
     * nothing to reconnect, so it is not carried.
     */
    internal fun profileEntries(
        personas: List<PersonaObject>,
        lorebookNames: Map<String, String>
    ): List<CompanionProfileEntry> = personas.map { p ->
        val coreKept = p.coreLoreBookId.isNotBlank() &&
            lorebookNames.containsKey(p.coreLoreBookId)
        val additionalKept = p.additionalLoreBookIdList()
            .filter { lorebookNames.containsKey(it) }
        val variants = portablePromptVariants(p)
        CompanionProfileEntry(
            id = p.id,
            label = p.label,
            prompt = PortablePromptVariantRules.defaultVariant(variants).text,
            promptVariants = variants,
            activationPromptId = p.activationPromptId,
            coreLoreBookId = if (coreKept) p.coreLoreBookId else "",
            coreLoreBookName = if (coreKept) lorebookNames[p.coreLoreBookId] else null,
            additionalLoreBookIds = additionalKept,
            additionalLoreBookNames = additionalKept.associateWith { lorebookNames.getValue(it) },
            autoLoadLastLoreBooks = p.autoLoadLastLoreBooks,
            lastUsedLoreBookIds = p.lastUsedLoreBookIdList(),
            avatarRef = p.avatarRef,
            chatNameFontId = p.chatNameFontId,
            chatNameSizeSp = p.chatNameSizeSp,
            chatNameFontStyle = p.chatNameFontStyle
        )
    }

    /**
     * The companion's complete ordered prompt list, each id, name and text
     * copied as-is. The default flag follows the app's own effective-default
     * rule ([CompanionPromptVariant.defaultPrompt]: the first variant marked
     * default, otherwise the first variant), so a stored list is carried with
     * exactly the meaning the app already gives it. A companion with no
     * variant list gets the same deterministic single "Prompt 1" variant the
     * version-1 reader produces.
     */
    internal fun portablePromptVariants(persona: PersonaObject): List<PortablePromptVariant> {
        val stored = persona.promptVariants
        if (stored.isEmpty()) {
            return PortablePromptVariantRules.legacySingleVariant(persona.id, persona.prompt)
        }
        val defaultIndex = stored.indexOfFirst { it.isDefault }.coerceAtLeast(0)
        return stored.mapIndexed { index, variant ->
            PortablePromptVariant(
                id = variant.id,
                name = variant.name,
                text = variant.text,
                isDefault = index == defaultIndex
            )
        }
    }

    /**
     * Reads the linked lorebooks' names for the manifest. Returns null when
     * the lorebook database exists but cannot be read — the export must
     * refuse rather than carry nameless links or drop links whose books are
     * actually present. When no lorebook database exists at all, no books
     * exist: every link is already dead on this device and an empty map is
     * the truthful answer.
     */
    internal fun captureLorebookNames(
        context: Context,
        personas: List<PersonaObject>
    ): Map<String, String>? {
        val referenced = LinkedHashSet<String>()
        for (p in personas) {
            if (p.coreLoreBookId.isNotBlank()) referenced.add(p.coreLoreBookId)
            referenced.addAll(p.additionalLoreBookIdList())
        }
        if (referenced.isEmpty()) return emptyMap()
        if (!LoreBookStore.isProvisioned(context)) return emptyMap()
        if (DatabaseHealthState.isDegraded(context, BackupType.LOREBOOK)) return null
        return try {
            val store = LoreBookStore.getInstance(context)
            val names = HashMap<String, String>()
            for (id in referenced) {
                store.getBook(id)?.name?.let { names[id] = it }
            }
            names
        } catch (_: Exception) {
            null
        }
    }

    /** Every Profile Images hash referenced by an included record (§2.5). */
    private fun collectImageHashes(
        profiles: List<CompanionProfileEntry>,
        roleplayTables: Map<String, List<Map<String, Any?>>>
    ): LinkedHashSet<String> {
        val hashes = LinkedHashSet<String>()
        for (p in profiles) {
            if (p.avatarRef.isNotBlank()) hashes.add(p.avatarRef)
        }
        for (table in listOf("user_personas", "roleplay_characters")) {
            for (row in roleplayTables[table].orEmpty()) {
                val ref = row["image_ref"] as? String ?: continue
                if (ref.isNotBlank()) hashes.add(ref)
            }
        }
        return hashes
    }

    internal fun writeZip(
        staged: File,
        manifest: CompanionBackupManifest,
        imageFiles: Map<String, File>
    ) {
        ZipOutputStream(staged.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(CompanionBackupFormat.MANIFEST_ENTRY))
            zip.write(CompanionBackupCodec.toJson(manifest).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            for ((hash, file) in imageFiles) {
                zip.putNextEntry(ZipEntry(CompanionBackupFormat.imageEntryName(hash)))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    private fun appVersion(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
    } catch (_: Exception) {
        "unknown"
    }
}
