/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/

package org.teslasoft.assistant.preferences.backup.portable

import android.content.Context
import org.teslasoft.assistant.preferences.backup.companion.CompanionBackupManifest
import org.teslasoft.assistant.preferences.backup.companion.CompanionBackupValidator
import org.teslasoft.assistant.preferences.memory.MemoryPortableGroup

/**
 * Read-only package gates. [validate] is the complete semantic gate used when
 * a backup is written: it invokes the same category parsers and preparers used
 * to build restore participants, then proves cross-category reference closure
 * and the current manifest's declared record counts. Restore uses only
 * [validatePackage] before the user's category selection is applied; each
 * selected category is then parsed on its own, so an unselected category can
 * never refuse a restore (owner ruling, September 2026).
 */
object PortableRecoverySemanticValidator {
    sealed interface Result {
        data class Valid(
            val inventory: PortableRestoreInventory.Inventory,
            val recordCounts: Map<PortableRestoreCategory, Long>,
            /** Generated images chats point to that the image catalog does not
             *  have: chat id -> those image ids. A backup still completes without
             *  them (owner ruling, Nov 18 2026); restore already handles
             *  missing references. */
            val missingGeneratedImagesByChat: Map<String, Set<String>> = emptyMap()
        ) : Result
        /** [detail] names the failed check without quoting content, for the Error Log. */
        data class Invalid(val detail: String) : Result
        data object TooLarge : Result
    }

    fun validate(
        context: Context,
        artifacts: List<PortablePackage.ValidatedArtifact>,
        declaredCategories: Set<PortableRestoreCategory>? = null,
        explicitlyEmptyCategories: Set<PortableRestoreCategory> = emptySet(),
        declaredRecordCounts: Map<PortableRestoreCategory, Long> = emptyMap()
    ): Result = try {
        validateInternal(
            context,
            artifacts,
            declaredCategories,
            explicitlyEmptyCategories,
            declaredRecordCounts
        )
    } catch (e: Exception) {
        Result.Invalid(PortableRestoreDiagnostics.unexpected(e))
    }

    /**
     * Whole-package checks only: every declared artifact was staged, has a
     * known type, and fits its size limit, and the inventory agrees with the
     * manifest. No category content is parsed here.
     */
    fun validatePackage(
        artifacts: List<PortablePackage.ValidatedArtifact>,
        declaredCategories: Set<PortableRestoreCategory>? = null,
        explicitlyEmptyCategories: Set<PortableRestoreCategory> = emptySet()
    ): Result = try {
        when (val checked = checkArtifacts(artifacts, forRestore = true)) {
            null -> {
                val inventory = PortableRestoreInventory.from(
                    artifacts, declaredCategories, explicitlyEmptyCategories
                )
                if (inventory.explicitlyEmpty.any { it !in inventory.available }) {
                    Result.Invalid("a category is declared empty but not available")
                } else Result.Valid(inventory, emptyMap())
            }
            else -> checked
        }
    } catch (e: Exception) {
        Result.Invalid(PortableRestoreDiagnostics.unexpected(e))
    }

    /**
     * Why [validatePackage] refused, for the restore Error Log only. Names
     * only artifact types, categories and error types; never an entry name,
     * which can contain an image hash.
     */
    fun packageProblem(
        artifacts: List<PortablePackage.ValidatedArtifact>,
        declaredCategories: Set<PortableRestoreCategory>? = null,
        explicitlyEmptyCategories: Set<PortableRestoreCategory> = emptySet()
    ): String = try {
        artifacts.firstOrNull { !it.stagedFile.isFile }?.let {
            return "a staged artifact of type ${it.type} is missing"
        }
        artifacts.firstOrNull { PortableRecoveryLimits.maxDecodedBytes(it.entryName, it.type) == null }?.let {
            return "an artifact of type ${it.type} is not a known restore artifact"
        }
        artifacts.firstOrNull {
            !PortableRecoveryLimits.acceptsForRestore(it.entryName, it.type, it.stagedFile.length())
        }?.let {
            return "an artifact of type ${it.type} is larger than the size limit"
        }
        val inventory = PortableRestoreInventory.from(artifacts, declaredCategories, explicitlyEmptyCategories)
        inventory.explicitlyEmpty.firstOrNull { it !in inventory.available }?.let {
            return "category ${it.key} is declared empty but not available"
        }
        "no_reason_given"
    } catch (e: Exception) {
        PortableRestoreDiagnostics.unexpected(e)
    }

    private fun checkArtifacts(
        artifacts: List<PortablePackage.ValidatedArtifact>,
        forRestore: Boolean = false
    ): Result? {
        artifacts.forEach { artifact ->
            if (!artifact.stagedFile.isFile) {
                return Result.Invalid("a staged artifact of type ${artifact.type} is missing")
            }
            if (PortableRecoveryLimits.maxDecodedBytes(artifact.entryName, artifact.type) == null) {
                return Result.Invalid("an artifact of type ${artifact.type} is not a known backup artifact")
            }
            val size = artifact.stagedFile.length()
            val fits = if (forRestore) {
                PortableRecoveryLimits.acceptsForRestore(artifact.entryName, artifact.type, size)
            } else {
                PortableRecoveryLimits.accepts(artifact.entryName, artifact.type, size)
            }
            if (!fits) return Result.TooLarge
        }
        return null
    }

    /** The writer already scanned its private staging file to collect attachments.
     * Reuse only that exact file instance during this capture. Reopened packages
     * always enter through validate() and parse the actual packaged bytes. */
    internal fun validateCapture(
        context: Context,
        artifacts: List<PortablePackage.ValidatedArtifact>,
        declaredCategories: Set<PortableRestoreCategory>,
        explicitlyEmptyCategories: Set<PortableRestoreCategory>,
        stagedChats: java.io.File,
        summary: ChatsArtifactScanner.Summary
    ): Result = try {
        validateInternal(context, artifacts, declaredCategories, explicitlyEmptyCategories,
            emptyMap(), stagedChats, summary)
    } catch (e: Exception) {
        Result.Invalid(PortableRestoreDiagnostics.unexpected(e))
    }

    private fun validateInternal(
        context: Context,
        artifacts: List<PortablePackage.ValidatedArtifact>,
        declaredCategories: Set<PortableRestoreCategory>?,
        explicitlyEmptyCategories: Set<PortableRestoreCategory>,
        declaredRecordCounts: Map<PortableRestoreCategory, Long>,
        stagedChats: java.io.File? = null,
        summary: ChatsArtifactScanner.Summary? = null
    ): Result {
        checkArtifacts(artifacts)?.let { return it }

        val inventory = PortableRestoreInventory.from(
            artifacts, declaredCategories, explicitlyEmptyCategories
        )
        val available = inventory.available
        inventory.explicitlyEmpty.firstOrNull { it !in available }?.let {
            return Result.Invalid("category ${it.key} is declared empty but not available")
        }

        // Read one message at a time: the chats artifact has no size ceiling
        // of its own beyond the malformed-archive guard in checkArtifacts.
        val chats = artifact(artifacts, PortablePackage.TYPE_CHATS_JSON)?.let { source ->
            if (summary != null && source.stagedFile === stagedChats) return@let summary
            when (val scanned = source.stagedFile.bufferedReader(Charsets.UTF_8).use { ChatsArtifactScanner.scan(it) }) {
                is ChatsArtifactScanner.Result.Ok -> scanned.summary
                is ChatsArtifactScanner.Result.Rejected ->
                    return Result.Invalid("chats: ${scanned.reason}: ${scanned.detail}")
                is ChatsArtifactScanner.Result.Unreadable ->
                    return Result.Invalid("chats: ${scanned.detail}")
            }
        }
        val pdfAssets = PdfAttachmentPortableBackup.prepareRestore(artifacts)
            ?: return Result.Invalid("the PDF attachments could not be read")
        if (pdfAssets.isNotEmpty() && chats == null) {
            return Result.Invalid("PDF attachments are present without chats")
        }
        if (chats != null && chats.requiredPdfHashes != pdfAssets.keys) {
            return Result.Invalid(
                "the chats need ${chats.requiredPdfHashes.size} PDF(s) and the backup carries ${pdfAssets.size}; " +
                    "${(chats.requiredPdfHashes - pdfAssets.keys).size} needed but missing, " +
                    "${(pdfAssets.keys - chats.requiredPdfHashes).size} carried but not needed"
            )
        }

        val snapshotImages = ResponseGroupAttachmentBackup.prepareImages(artifacts)
            ?: return Result.Invalid("snapshot images failed identity validation")
        val snapshotRefs = chats?.snapshotImageRefs.orEmpty()
        if (snapshotImages.keys != snapshotRefs.mapTo(HashSet()) { it.attachment.fileName } ||
            snapshotRefs.any { !ResponseGroupAttachmentBackup.matches(snapshotImages.getValue(it.attachment.fileName), it.attachment) }) {
            return Result.Invalid("snapshot image assets do not match chat references")
        }

        val generated = when (val prepared = GeneratedImagePortableRestoreManager.prepare(artifacts)) {
            is GeneratedImagePortableRestoreManager.PrepareResult.Ready -> prepared.prepared
            GeneratedImagePortableRestoreManager.PrepareResult.Absent -> null
            is GeneratedImagePortableRestoreManager.PrepareResult.Invalid ->
                return Result.Invalid("the generated images could not be read")
        }

        val identityArtifact = artifact(
            artifacts, PortablePackage.TYPE_COMPANION_ROLEPLAY_ARCHIVE
        )
        val identities = identityArtifact?.let {
            (CompanionBackupValidator.validate(it.stagedFile) as?
                CompanionBackupValidator.Verdict.Valid)?.manifest
                ?: return Result.Invalid("the companions archive failed validation")
        }

        val profile = if (artifacts.any {
                it.type == PortablePackage.TYPE_SQLITE_DB && it.entryName == "user_images.db"
            }
        ) {
            (ProfileImagePortableRestoreManager.prepare(artifacts) as?
                ProfileImagePortableRestoreManager.Result.Ready)?.prepared
                ?: return Result.Invalid("the profile images could not be read")
        } else {
            if (artifacts.any { it.type == PortablePackage.TYPE_PROFILE_IMAGE_ASSET }) {
                return Result.Invalid("profile images are present without their catalog")
            }
            null
        }

        val memoryArtifactPresent = artifacts.any {
            it.type == PortablePackage.TYPE_SQLCIPHER_DB && it.entryName == "memory.db"
        }
        val memories = if (memoryArtifactPresent) {
            UnifiedPortableRestore.readIncomingMemory(
                artifacts, MemoryPortableGroup.MEMORIES, incomingIsEmpty = false
            ) ?: return Result.Invalid("the memories could not be read")
        } else null
        val modelRules = if (memoryArtifactPresent) {
            UnifiedPortableRestore.readIncomingMemory(
                artifacts, MemoryPortableGroup.MODEL_RULES, incomingIsEmpty = false
            ) ?: return Result.Invalid("the model rules could not be read")
        } else null

        val lorebookArtifactPresent = artifacts.any {
            it.type == PortablePackage.TYPE_SQLCIPHER_DB && it.entryName == "lorebook.db"
        }
        val lorebooks = if (lorebookArtifactPresent) {
            UnifiedPortableRestore.readIncomingLorebooks(
                context.applicationContext, artifacts, incomingIsEmpty = false
            ) ?: return Result.Invalid("the lorebooks could not be read")
        } else null

        val endpointArtifact = artifact(artifacts, PortablePackage.TYPE_MODEL_ENDPOINT_SETTINGS)
        val endpoints = endpointArtifact?.let { source ->
            if (source.stagedFile.length() > PortableRecoveryLimits.MODEL_ENDPOINT_SETTINGS_BYTES) {
                return Result.TooLarge
            }
            (ModelEndpointPortableCodec.parse(source.stagedFile.readText(Charsets.UTF_8)) as?
                ModelEndpointPortableCodec.Result.Ok)?.data
                ?: return Result.Invalid("the model and endpoint settings could not be read")
        }

        val settingsArtifact = artifact(artifacts, PortablePackage.TYPE_APP_SETTINGS)
        val settings = settingsArtifact?.let { source ->
            if (source.stagedFile.length() > PortableRecoveryLimits.APP_SETTINGS_BYTES) {
                return Result.TooLarge
            }
            (AppSettingsPortableCodec.parse(source.stagedFile.readText(Charsets.UTF_8)) as?
                AppSettingsPortableCodec.Result.Ok)?.data
                ?: return Result.Invalid("the app settings could not be read")
        }

        if (!requiredArtifactsAgreeWithInventory(
                available, inventory.explicitlyEmpty, chats != null, generated, identities, profile,
                memoryArtifactPresent, lorebookArtifactPresent, endpoints, settings
            )
        ) return Result.Invalid("the artifacts present do not match the categories declared")

        val generatedIds = generated?.snapshot?.active.orEmpty().mapTo(HashSet()) { it.imageId }
        val missingGeneratedImagesByChat = missingGeneratedImages(
            chats?.requiredImageIdsByChat.orEmpty(), generatedIds
        )

        val identityImageHashes = identityImageHashes(identities)
        val carriedIdentityImages = identities?.images.orEmpty().mapTo(HashSet()) { it.hash }
        if (!carriedIdentityImages.containsAll(identityImageHashes)) {
            return Result.Invalid("companion images are referenced but not carried")
        }
        if (declaredCategories != null && PortableRestoreCategory.PROFILE_IMAGES in available) {
            val profileHashes = profile?.records.orEmpty().mapTo(HashSet()) { it.hash }
            if (!profileHashes.containsAll(identityImageHashes)) {
                return Result.Invalid("companion images are missing from the profile images")
            }
        }

        if (declaredCategories != null && PortableRestoreCategory.LOREBOOKS in available) {
            val bookIds = lorebooks?.books.orEmpty().mapTo(HashSet()) { it.id }
            if (!bookIds.containsAll(identityLorebookIds(identities))) {
                return Result.Invalid("companions reference lorebooks that are not in the backup")
            }
        }

        val counts = recordCounts(
            chats?.chatCount?.toLong(), generated, identities, profile, memories, modelRules, lorebooks, endpoints, settings
        )
        if (declaredRecordCounts.isNotEmpty() &&
            declaredRecordCounts != counts.filterKeys(declaredRecordCounts.keys::contains)
        ) {
            val differing = declaredRecordCounts.filter { (category, count) -> counts[category] != count }
                .map { (category, count) -> "${category.key} declared $count, found ${counts[category]}" }
            return Result.Invalid("record counts disagree: ${differing.joinToString("; ")}")
        }
        return Result.Valid(inventory, counts, missingGeneratedImagesByChat)
    }

    /** Chat id -> its required generated images that [catalogIds] lacks;
     *  chats with none missing are left out. */
    internal fun missingGeneratedImages(
        requiredByChat: Map<String, Set<String>>,
        catalogIds: Set<String>
    ): Map<String, Set<String>> = requiredByChat
        .mapValues { (_, ids) -> ids.filterTo(LinkedHashSet()) { it !in catalogIds } }
        .filterValues { it.isNotEmpty() }

    /** The declared-count projection for each category, shared by the full
     * gate and by selected-category restore planning. */
    internal fun recordCounts(
        chatCount: Long?,
        generated: GeneratedImagePortableRestoreManager.Prepared?,
        identities: CompanionBackupManifest?,
        profile: ProfileImagePortableRestoreManager.Prepared?,
        memories: org.teslasoft.assistant.preferences.memory.MemoryPortableRows?,
        modelRules: org.teslasoft.assistant.preferences.memory.MemoryPortableRows?,
        lorebooks: LorebookPortableData?,
        endpoints: ModelEndpointPortableCodec.Data?,
        settings: AppSettingsPortableData?
    ): Map<PortableRestoreCategory, Long> = linkedMapOf(
            PortableRestoreCategory.CHATS to (chatCount ?: 0L),
            PortableRestoreCategory.GENERATED_IMAGES to
                (generated?.snapshot?.let { it.active.size + it.tombstones.size }?.toLong() ?: 0L),
            PortableRestoreCategory.COMPANIONS to (identities?.companionProfiles?.size?.toLong() ?: 0L),
            PortableRestoreCategory.GLAMOURS to identityTableCount(identities, "user_personas"),
            PortableRestoreCategory.ROLEPLAY to roleplayRecordCount(identities),
            PortableRestoreCategory.PROFILE_IMAGES to (profile?.records?.size?.toLong() ?: 0L),
            PortableRestoreCategory.ACTIVATION_PROMPTS to
                (identities?.activationPrompts?.size?.toLong() ?: 0L),
            PortableRestoreCategory.SYSTEM_PROMPTS to
                (identities?.systemPrompts?.size?.toLong() ?: 0L),
            PortableRestoreCategory.MODEL_ENDPOINT_SETTINGS to
                (endpoints?.let { it.endpoints.size + it.favorites.size }?.toLong() ?: 0L),
            PortableRestoreCategory.SETTINGS to (settings?.recordCount ?: 0L),
            PortableRestoreCategory.MODEL_RULES to rowCount(modelRules),
            PortableRestoreCategory.MEMORIES to rowCount(memories),
            PortableRestoreCategory.LOREBOOKS to
                (lorebooks?.let { it.books.size + it.entries.size + it.deletedEntries.size }?.toLong() ?: 0L)
        )

    fun declarations(
        artifacts: List<PortablePackage.ValidatedArtifact>,
        counts: Map<PortableRestoreCategory, Long>
    ): List<PortablePackage.CategoryDeclaration> = PortableRestoreCategory.entries.map { category ->
        val names = categoryArtifactNames(category, artifacts)
        PortablePackage.CategoryDeclaration(
            category,
            if (names.isEmpty()) PortablePackage.CategoryRepresentation.EMPTY
            else PortablePackage.CategoryRepresentation.ARTIFACTS,
            names,
            counts.getValue(category)
        )
    }

    private fun requiredArtifactsAgreeWithInventory(
        available: Set<PortableRestoreCategory>,
        empty: Set<PortableRestoreCategory>,
        chatsPresent: Boolean,
        generated: GeneratedImagePortableRestoreManager.Prepared?,
        identities: CompanionBackupManifest?,
        profile: ProfileImagePortableRestoreManager.Prepared?,
        memoryPresent: Boolean,
        lorebooksPresent: Boolean,
        endpoints: ModelEndpointPortableCodec.Data?,
        settings: AppSettingsPortableData?
    ): Boolean {
        fun present(category: PortableRestoreCategory, value: Boolean): Boolean =
            if (category in empty) !value else category !in available || value
        return present(PortableRestoreCategory.CHATS, chatsPresent) &&
            present(PortableRestoreCategory.GENERATED_IMAGES, generated != null) &&
            IDENTITY_CATEGORIES.all { present(it, identities != null) } &&
            present(PortableRestoreCategory.PROFILE_IMAGES, profile != null) &&
            present(PortableRestoreCategory.MEMORIES, memoryPresent) &&
            present(PortableRestoreCategory.MODEL_RULES, memoryPresent) &&
            present(PortableRestoreCategory.LOREBOOKS, lorebooksPresent) &&
            present(PortableRestoreCategory.MODEL_ENDPOINT_SETTINGS, endpoints != null) &&
            present(PortableRestoreCategory.SETTINGS, settings != null)
    }

    private fun artifact(
        artifacts: List<PortablePackage.ValidatedArtifact>,
        type: String
    ): PortablePackage.ValidatedArtifact? = artifacts.singleOrNull { it.type == type }

    private fun identityImageHashes(manifest: CompanionBackupManifest?): Set<String> {
        if (manifest == null) return emptySet()
        val hashes = manifest.companionProfiles.mapNotNullTo(LinkedHashSet()) {
            it.avatarRef.takeIf(String::isNotBlank)
        }
        listOf("user_personas", "roleplay_characters").forEach { table ->
            manifest.roleplayTables[table].orEmpty().mapNotNullTo(hashes) {
                (it["image_ref"] as? String)?.takeIf(String::isNotBlank)
            }
        }
        return hashes
    }

    private fun identityLorebookIds(manifest: CompanionBackupManifest?): Set<String> {
        if (manifest == null) return emptySet()
        val ids = LinkedHashSet<String>()
        manifest.companionProfiles.forEach { profile ->
            profile.coreLoreBookId.takeIf(String::isNotBlank)?.let(ids::add)
            ids.addAll(profile.additionalLoreBookIds)
        }
        return ids
    }

    private fun identityTableCount(manifest: CompanionBackupManifest?, table: String): Long =
        manifest?.roleplayTables?.get(table).orEmpty().size.toLong()

    private fun roleplayRecordCount(manifest: CompanionBackupManifest?): Long =
        manifest?.roleplayTables.orEmpty()
            .filterKeys { it != "companions" && it != "user_personas" }
            .values.sumOf { it.size.toLong() }

    private fun rowCount(rows: org.teslasoft.assistant.preferences.memory.MemoryPortableRows?): Long =
        rows?.tables.orEmpty().values.sumOf { it.size.toLong() }

    private fun categoryArtifactNames(
        category: PortableRestoreCategory,
        artifacts: List<PortablePackage.ValidatedArtifact>
    ): Set<String> = artifacts.filter { artifact ->
        when (category) {
            PortableRestoreCategory.CHATS -> artifact.type in setOf(
                PortablePackage.TYPE_CHATS_JSON, PortablePackage.TYPE_CHAT_PDF_ASSET, ResponseGroupAttachmentBackup.TYPE_IMAGE
            )
            PortableRestoreCategory.GENERATED_IMAGES -> artifact.type in setOf(
                PortablePackage.TYPE_GENERATED_IMAGES_CATALOG,
                PortablePackage.TYPE_GENERATED_IMAGE_ASSET
            )
            PortableRestoreCategory.COMPANIONS,
            PortableRestoreCategory.GLAMOURS,
            PortableRestoreCategory.ROLEPLAY,
            PortableRestoreCategory.ACTIVATION_PROMPTS,
            PortableRestoreCategory.SYSTEM_PROMPTS ->
                artifact.type == PortablePackage.TYPE_COMPANION_ROLEPLAY_ARCHIVE
            PortableRestoreCategory.PROFILE_IMAGES -> artifact.type == PortablePackage.TYPE_PROFILE_IMAGE_ASSET ||
                (artifact.type == PortablePackage.TYPE_SQLITE_DB && artifact.entryName == "user_images.db")
            PortableRestoreCategory.MODEL_ENDPOINT_SETTINGS ->
                artifact.type == PortablePackage.TYPE_MODEL_ENDPOINT_SETTINGS
            PortableRestoreCategory.SETTINGS -> artifact.type == PortablePackage.TYPE_APP_SETTINGS
            PortableRestoreCategory.MODEL_RULES,
            PortableRestoreCategory.MEMORIES -> artifact.type == PortablePackage.TYPE_SQLCIPHER_DB &&
                artifact.entryName == "memory.db"
            PortableRestoreCategory.LOREBOOKS -> artifact.type == PortablePackage.TYPE_SQLCIPHER_DB &&
                artifact.entryName == "lorebook.db"
        }
    }.mapTo(LinkedHashSet()) { it.entryName }

    private val IDENTITY_CATEGORIES = setOf(
        PortableRestoreCategory.COMPANIONS,
        PortableRestoreCategory.GLAMOURS,
        PortableRestoreCategory.ROLEPLAY,
        PortableRestoreCategory.ACTIVATION_PROMPTS,
        PortableRestoreCategory.SYSTEM_PROMPTS
    )
}
