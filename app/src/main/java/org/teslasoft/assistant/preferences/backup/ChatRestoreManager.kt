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

package org.teslasoft.assistant.preferences.backup

import android.content.Context
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority
import java.io.InputStream
import java.security.DigestInputStream
import org.json.JSONObject
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.SnapshotRegistry
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Same-device chat recovery restore (Build Phase 3 item 5): a wholesale,
 * journaled REPLACEMENT of encrypted chat storage from a verified chats
 * recovery archive. ENGINE ONLY in this phase — the user-facing flow that
 * invokes it ships with the Build Phase 4 chat-recovery wording set, which
 * the owner has not approved yet (build plan Build Phase 4 item 6: "Each
 * lands only after the owner approves the words in chat"). Nothing calls
 * [restoreFromArchive] from UI today; [resumeIfPending] runs at startup so a
 * swap interrupted by process death is finished from its verified staging.
 *
 * Required sequence (all inside, in order):
 *  validate the COMPLETE archive (manifest + per-file hashes + strict entry
 *  whitelist) → extract into staging → re-verify the staged bytes → under
 *  CHAT_LIST_LOCK: quarantine every current chat file (SnapshotRegistry-
 *  indexed pre-restore copies) → journal SWAPPING → replace the chat file
 *  set → clear the journal. The caller then performs the controlled app
 *  restart: live SharedPreferences/SecurePrefs handles cache the OLD files
 *  in memory, so the process must not keep running on them.
 *
 * Boundaries (plan): repairs damaged chat FILES on this phone; it cannot
 * cure a lost Keystore key (Round-4 lock machinery owns that case). The
 * pending-operation gate and the dependent-store rebase are owned by
 * [ChatSetReplacementCoordinator], which this manager calls before staging and
 * after the verified swap. Lock order respected: CHAT_LIST_LOCK is taken here,
 * always BEFORE the SecurePrefs monitor and never the reverse — the verified
 * order documented in ChatSnapshotManifest. The dependent-store rebase runs
 * inside CHAT_LIST_LOCK and does reach SecurePrefs (cache eviction, the Search
 * journal), which is exactly that outer→inner order, so it cannot invert with
 * any existing path.
 */
object ChatRestoreManager {

    @androidx.annotation.VisibleForTesting
    internal var observeSwapFailure: ((Exception) -> Unit)? = null

    internal const val UNTOUCHED = "chat_swap_not_started"
    private const val FILE = "storage_health"
    private const val KEY_PHASE = "chatrestore.phase"
    private const val KEY_STAGING = "chatrestore.staging_dir"
    private const val KEY_FILES = "chatrestore.files"

    data class Result(val ok: Boolean, val detail: String?)

    /** The converter uses the restore engine's own reader as its final gate. */
    internal fun archivePassesValidation(archive: File): Boolean =
        try {
            readAndVerifyArchive(archive)
            true
        } catch (_: Exception) {
            false
        }

    /** True while an interrupted chat recovery restore is still unfinished. */
    fun hasPendingRecovery(context: Context): Boolean = try {
        prefs(context.applicationContext).getString(KEY_PHASE, null) != null
    } catch (_: Exception) {
        true
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun sharedPrefsDir(context: Context) = File(context.dataDir, "shared_prefs")

    /**
     * Restore chat storage from [archive]. Runs on a worker thread only.
     * On success the app MUST be restarted by the caller before any chat
     * read/write happens.
     */
    fun restoreFromArchive(context: Context, archive: File): Result =
        restoreFromArchive(context, archive, null, false)

    /** The outer transaction has already saved exact rollback bytes. Before
     * publishing, fence those bytes against changes during archive creation. */
    internal fun restoreFromArchive(
        context: Context, archive: File, baseline: File?, rollingBack: Boolean,
        available: () -> Long = { context.filesDir.usableSpace }
    ): Result {
        val appContext = context.applicationContext
        if (!ChatStorageAuthority.legacy(appContext)) return Result(false, "chat storage unavailable")
        // Phase 9.1 steps 1–2: settle every recoverable pending operation, then
        // refuse with a typed reason if any incompatible journal is still
        // pending. The coordinator owns this so a future replace/import reuses
        // the same gate rather than re-checking journals ad hoc.
        ChatSetReplacementCoordinator.settleOrRefuse(appContext)?.let {
            return Result(false, it.detail())
        }

        // ---- 1. validate the whole archive before touching anything ----
        val verified: VerifiedArchive
        val original: VerifiedArchive?
        try {
            verified = readAndVerifyArchive(archive)
            original = baseline?.let(::readAndVerifyArchive)
        } catch (e: Exception) {
            return Result(false, "archive failed verification: ${e.javaClass.simpleName}")
        }
        val entries = verified.entries

        // ---- 2. extract to staging + re-verify the staged bytes ----
        val staging = File(appContext.filesDir, "chat_restore_staging/${SnapshotRegistry.uniqueSuffix()}")
        try {
            if (!staging.mkdirs()) return Result(false, "could not create staging")
            ZipFile(archive).use { zip ->
                for ((name, hash) in entries) {
                    val staged = File(staging, name)
                    zip.getInputStream(checkNotNull(zip.getEntry(name))).use { input ->
                        staged.outputStream().use { output ->
                            input.copyTo(output)
                            output.fd.sync()
                        }
                    }
                    check(staged.inputStream().use(::digest) == hash)
                }
            }
            check(DurableRecoveryFileOps.syncDirectory(staging))
            check(DurableRecoveryFileOps.syncDirectory(checkNotNull(staging.parentFile)))
        } catch (e: Exception) {
            try { staging.deleteRecursively() } catch (_: Exception) { }
            return Result(false, "staging failed: ${e.javaClass.simpleName}")
        }
        // The journal carries each staged file's expected SHA-256, so a swap
        // resumed after process death re-verifies the staged bytes by hash —
        // not merely their presence — before it replaces anything. A journal
        // commit that does not land stops the restore before it touches a file.
        val expectedHashes = entries
        if (!writeJournal(appContext, ChatRestorePlanner.PHASE_STAGED, staging.absolutePath, expectedHashes)) {
            try { staging.deleteRecursively() } catch (_: Exception) { }
            return Result(false, "could not journal the staged restore")
        }

        // ---- 3. the journaled swap, under the chat-list lock ----
        return synchronized(ChatPreferences.CHAT_LIST_LOCK) {
            try {
                // Re-check the pending-operation gate INSIDE the lock, before any
                // file is touched. settleOrRefuse ran before staging, and chat
                // mutations that appeared since could have journaled a rename or
                // deletion or created a provisional conversation whose files this
                // swap would sweep. Every chat mutation takes CHAT_LIST_LOCK
                // (provisional creation included, since Phase 9.1), so nothing can
                // interleave while this holds the lock; anything that completed in
                // the window between settleOrRefuse and here is caught now and the
                // restore refuses rather than replacing over it. No settling is
                // done inside the lock — only the check.
                ChatSetReplacementCoordinator.pendingBlockNow(appContext)?.let {
                    return@synchronized Result(false, it.detail())
                }
                val dir = sharedPrefsDir(appContext)
                val live = checkNotNull(dir.listFiles())
                check(live.none { it.name.endsWith(".bak") &&
                    ChatRestorePlanner.isChatStorageFileName(it.name.removeSuffix(".bak")) })
                val originalBytes = live.filter { ChatRestorePlanner.isChatStorageFileName(it.name) }.sumOf { it.length() }
                val desiredBytes = entries.keys.sumOf { File(staging, it).length() }
                // Keep space for the quarantine, new files and re-extraction of
                // rollback data. A rollback already has a quarantine and must
                // never make a second snapshot of a partially published set.
                if (!rollingBack) {
                    check(available() > originalBytes + desiredBytes +
                        (if (original != null) originalBytes else 0L))
                    if (original != null) verifyLiveSet(appContext, original.entries)
                    quarantineCurrentChatFiles(appContext)
                }
                if (baseline != null) {
                    val untouched = File(baseline.parentFile, UNTOUCHED)
                    check(untouched.isFile && DurableRecoveryFileOps.deleteAndSync(untouched))
                }
                // A SWAPPING commit that does not land stops before any file is
                // replaced: the persisted phase is still STAGED, so startup
                // discards the staging and leaves the live files untouched.
                if (!writeJournal(appContext, ChatRestorePlanner.PHASE_SWAPPING, staging.absolutePath, expectedHashes)) {
                    return@synchronized Result(false, "could not journal the swap")
                }
                performSwap(appContext, staging, entries.keys)
                // Prove the live set is exactly the manifest before the journal
                // is cleared: a failed delete or truncated copy fails the restore
                // here, and the still-SWAPPING journal keeps recovery pointed at
                // verified staging and the pre-restore quarantine.
                verifyLiveSet(appContext, expectedHashes)
                // Phase 9.1 steps 9–11: source generation, cache invalidation,
                // and the dependent-store rebase. The journal is cleared (step 12)
                // ONLY when the rebase is durable — otherwise the verified swap
                // stands but a dependent store (the source-generation stamp or the
                // generated-image rescan queue) did not commit, so the SWAPPING
                // journal and staging are kept and the resume path
                // retries the rebase idempotently at the next start rather than
                // reporting a success that left a stale derived store behind.
                val rebase = ChatSetReplacementCoordinator.onAuthoritativeChatSetReplaced(
                    appContext, verified.declaredChatIds
                )
                if (!rebase.ok) {
                    return@synchronized Result(
                        false,
                        "chat set replaced but ${rebase.detail()}; it will be retried at the next start"
                    )
                }
                verifyLiveSet(appContext, expectedHashes)
                clearJournal(appContext)
                try { staging.deleteRecursively() } catch (_: Exception) { }
                DatabaseHealthState.logHealth(appContext, "info",
                    "Chat storage restored from recovery backup ${archive.name} (${entries.size} files). " +
                        "Previous files preserved in storage_recovery. App restart required.")
                Result(true, null)
            } catch (e: Exception) {
                DatabaseHealthState.logHealth(appContext, "error",
                    "Chat restore failed mid-swap (${e.javaClass.simpleName}); the journal will finish it at next start.")
                observeSwapFailure?.invoke(e)
                Result(false, e.javaClass.simpleName)
            }
        }
    }

    /**
     * Startup recovery (MainApplication, BEFORE the outage reconcile and
     * before RenameJournal.reconcile): finish or discard an interrupted
     * restore per the pure [ChatRestorePlanner]. Idempotent; never throws.
     */
    fun resumeIfPending(context: Context) {
        if (!ChatStorageAuthority.legacy(context)) return
        val appContext = context.applicationContext
        try {
            val p = prefs(appContext)
            val phase = p.getString(KEY_PHASE, null) ?: return
            val stagingPath = p.getString(KEY_STAGING, null)
            val expectedHashes = readJournalHashes(p.getString(KEY_FILES, null))
            val names = expectedHashes.keys
            val staging = stagingPath?.let { File(it) }
            val stagingComplete = staging != null && expectedHashes.isNotEmpty() &&
                stagedBytesMatch(staging, expectedHashes)
            when (ChatRestorePlanner.planRecovery(phase, stagingComplete)) {
                ChatRestorePlanner.Recovery.NOTHING -> return
                ChatRestorePlanner.Recovery.RESUME_SWAP -> {
                    synchronized(ChatPreferences.CHAT_LIST_LOCK) {
                        performSwap(appContext, staging!!, names)
                        // Same final-set proof as the live path: if the resumed
                        // swap does not produce exactly the manifest set this
                        // throws, the journal is NOT cleared, and the next start
                        // retries from the still-verified staging.
                        verifyLiveSet(appContext, expectedHashes)
                    }
                    // The swap that finished here also replaced the authoritative
                    // set, so rebase the dependent stores. Clear the journal ONLY
                    // when the rebase is durable; a rebase that did not complete
                    // keeps the journal and staging so the next start retries it
                    // idempotently, rather than leaving a stale derived store.
                    val rebase = ChatSetReplacementCoordinator.onAuthoritativeChatSetReplaced(
                        appContext, ChatRestorePlanner.restoredChatIds(names)
                    )
                    if (rebase.ok) {
                        verifyLiveSet(appContext, expectedHashes)
                        clearJournal(appContext)
                        try { staging!!.deleteRecursively() } catch (_: Exception) { }
                        DatabaseHealthState.logHealth(appContext, "warning",
                            "An interrupted chat restore was finished from its verified staging at startup.")
                    } else {
                        DatabaseHealthState.logHealth(
                            appContext,
                            "error",
                            "Interrupted chat restore is waiting because ${rebase.detail()}."
                        )
                    }
                }
                ChatRestorePlanner.Recovery.DISCARD_STAGING -> {
                    clearJournal(appContext)
                    try { staging?.deleteRecursively() } catch (_: Exception) { }
                }
                ChatRestorePlanner.Recovery.UNRECOVERABLE -> {
                    clearJournal(appContext)
                    DatabaseHealthState.logHealth(appContext, "error",
                        "An interrupted chat restore could not be finished (staging incomplete). " +
                            "The pre-restore copies in storage_recovery are the recovery source.")
                }
            }
        } catch (_: Exception) { /* startup recovery must never crash launch */ }
    }

    // ---- internals ----------------------------------------------------------

    /** A verified archive: the exact name → digest to write, plus the manifest's
     *  full declared chat-id set. The declared set is a superset of the ids the
     *  entries name — a declared-but-empty chat carries no per-chat file — so it
     *  is what the rebase must invalidate/requeue, not just the ids with files. */
    private data class VerifiedArchive(
        val entries: Map<String, String>,
        val declaredChatIds: Set<String>
    )

    /** Full validation: manifest present + complete, every listed file
     *  present with matching SHA-256, no unexpected entries, every name on
     *  the strict chat-storage whitelist. Returns the entries and the manifest's
     *  declared chat-id set. */
    private fun readAndVerifyArchive(archive: File): VerifiedArchive {
        val out = LinkedHashMap<String, String>()
        val declaredChatIds = LinkedHashSet<String>()
        ZipFile(archive).use { zip ->
            val manifestEntry = zip.getEntry("manifest.json")
                ?: throw IllegalStateException("missing manifest")
            val meta = JSONObject(
                zip.getInputStream(manifestEntry).use { it.readBytes().toString(Charsets.UTF_8) }
            )
            if (!meta.optBoolean("complete", false)) throw IllegalStateException("archive marked incomplete")
            val fileHashes = meta.getJSONObject("file_hashes")

            // Phase 9.2 cross-check: the manifest's declared version and chat
            // set must match the exact archive entries before any file is read
            // or touched. Ignoring this is how a downlevel archive, a set with
            // no chat list, or a per-chat file for an undeclared chat could pass.
            val manifestVersion = if (meta.has("manifest_version")) meta.getInt("manifest_version") else null
            if (!meta.has("chats")) throw IllegalStateException("manifest has no chat set")
            val chatsArray = meta.getJSONArray("chats")
            val chatIds = (0 until chatsArray.length()).map { chatsArray.getJSONObject(it).getString("chat_id") }
            declaredChatIds.addAll(chatIds)
            val hashedEntryNames = HashSet<String>().apply {
                val keys = fileHashes.keys()
                while (keys.hasNext()) add(keys.next())
            }
            ChatRestorePlanner.manifestDefect(manifestVersion, chatIds, hashedEntryNames)?.let {
                throw IllegalStateException("manifest cross-check failed: $it")
            }

            val names = fileHashes.keys()
            while (names.hasNext()) {
                val name = names.next()
                if (!ChatRestorePlanner.isAllowedEntryName(name)) {
                    throw IllegalStateException("disallowed entry name")
                }
                val entry = zip.getEntry(name) ?: throw IllegalStateException("missing $name")
                val hash = zip.getInputStream(entry).use(::digest)
                if (hash != fileHashes.getString(name)) {
                    throw IllegalStateException("hash mismatch for $name")
                }
                out[name] = hash
            }
            val seen = HashSet<String>()
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val e = entries.nextElement()
                check(seen.add(e.name))
                if (e.name != "manifest.json" && e.name !in out) {
                    throw IllegalStateException("unexpected entry")
                }
            }
        }
        if (out.isEmpty()) throw IllegalStateException("archive holds no chat files")
        return VerifiedArchive(out, declaredChatIds)
    }

    /** Copy every current chat-storage file into an indexed pre-restore
     *  quarantine. A copy failure aborts the restore (throws) — the current
     *  files must be preserved before anything replaces them. */
    private fun quarantineCurrentChatFiles(context: Context) {
        val dir = sharedPrefsDir(context)
        val current = checkNotNull(dir.listFiles())
            .filter { ChatRestorePlanner.isChatStorageFileName(it.name) }
        if (current.isEmpty()) return
        val quarantineDir = File(context.filesDir, "storage_recovery")
        if (!quarantineDir.exists() && !quarantineDir.mkdirs()) {
            throw IllegalStateException("quarantine dir unavailable")
        }
        val marker = SnapshotRegistry.uniqueSuffix()
        for (file in current) {
            val copy = File(quarantineDir, "${file.name}.pre_restore_$marker")
            check(!copy.exists() && DurableRecoveryFileOps.copyAndSync(file, copy))
            SnapshotRegistry.record(
                context, copy.name,
                file.name.removePrefix("enc.").removeSuffix(".xml"),
                SnapshotRegistry.ORIGIN_PRE_RESTORE, "chat_restore"
            )
        }
    }

    /** The wholesale replacement: delete every current chat-storage file
     *  (already quarantined), then copy the staged set in. Idempotent — safe
     *  to re-run from startup recovery.
     *
     *  A delete or copy that does not take is a FAILURE, not something to
     *  swallow (Phase 9.2): a superseded file left behind, or a staged file
     *  that did not copy, is exactly the mixed old/new set this restore exists
     *  to prevent. Throwing here stops the restore with the journal still
     *  SWAPPING and the pre-restore quarantine intact, so recovery re-runs the
     *  copy from verified staging rather than leaving a half-replaced set. */
    private fun performSwap(context: Context, staging: File, names: Collection<String>) {
        val dir = sharedPrefsDir(context)
        for (file in checkNotNull(dir.listFiles())) {
            if (ChatRestorePlanner.isChatStorageFileName(file.name) && file.name !in names) {
                if (!file.delete() && file.exists()) {
                    throw IllegalStateException("could not delete a superseded chat file: ${file.name}")
                }
            }
        }
        for (name in names) {
            val staged = File(staging, name)
            // copyTo throws on an I/O failure; a target that ends up absent or
            // the wrong length is caught by the final live-set verification.
            check(DurableRecoveryFileOps.copyAndSync(staged, File(dir, name)))
        }
    }

    /** Verify the live chat-storage set EXACTLY matches the manifest after a
     *  swap (Phase 9.2 "verify the final active set"): every expected file
     *  present with its expected hash, and no unlisted chat-storage file left
     *  behind. Throws on any defect so the swap is not treated as complete and
     *  the journal is not cleared — recovery keeps the pre-restore quarantine
     *  as the source until a verified set is in place. */
    private fun verifyLiveSet(context: Context, expected: Map<String, String>) {
        val dir = sharedPrefsDir(context)
        val liveHashes = LinkedHashMap<String, String>()
        for (file in checkNotNull(dir.listFiles())) {
            if (ChatRestorePlanner.isChatStorageFileName(file.name)) {
                liveHashes[file.name] = file.inputStream().use(::digest)
            }
        }
        ChatRestorePlanner.liveSetDefect(expected, liveHashes)?.let {
            throw IllegalStateException("final live set does not match the manifest: $it")
        }
    }

    /** Durably records the restore journal and returns whether the commit
     *  actually landed. A failed commit must stop the restore before it
     *  quarantines or swaps — never proceed on an unrecorded plan. [fileHashes]
     *  maps each staged entry name to its expected SHA-256 so recovery can
     *  re-verify the staged bytes, not just their presence. */
    private fun writeJournal(
        context: Context,
        phase: String,
        stagingPath: String,
        fileHashes: Map<String, String>
    ): Boolean {
        return try {
            val files = JSONObject()
            for ((name, hash) in fileHashes) files.put(name, hash)
            val editor = prefs(context).edit()
            editor.putString(KEY_PHASE, phase)
            editor.putString(KEY_STAGING, stagingPath)
            editor.putString(KEY_FILES, files.toString())
            editor.commit()
        } catch (_: Exception) {
            false
        }
    }

    /** Every journaled file exists in staging AND its bytes hash to the
     *  expected value. A swap is finished from staging only when the staged
     *  bytes are proven, so a truncated or altered staging can never be copied
     *  over the live set — the pre-restore quarantine stays the recovery
     *  source instead. */
    private fun stagedBytesMatch(staging: File, expected: Map<String, String>): Boolean {
        for ((name, hash) in expected) {
            if (!ChatRestorePlanner.isAllowedEntryName(name)) return false
            val staged = File(staging, name)
            if (!staged.exists()) return false
            val actual = try { staged.inputStream().use(::digest) } catch (_: Exception) { return false }
            if (actual != hash) return false
        }
        return true
    }

    private fun clearJournal(context: Context) {
        check(prefs(context).edit().remove(KEY_PHASE).remove(KEY_STAGING).remove(KEY_FILES).commit())
    }

    /** Reads the journal's expected name → SHA-256 map. An old-format journal
     *  (a plain name array) or unreadable JSON yields an empty map, which
     *  recovery treats as "cannot verify" — the conservative outcome that keeps
     *  a swap from finishing against unproven staging. */
    private fun readJournalHashes(json: String?): Map<String, String> = try {
        if (json.isNullOrEmpty()) emptyMap()
        else {
            val obj = JSONObject(json)
            val out = LinkedHashMap<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) { val k = keys.next(); out[k] = obj.getString(k) }
            out
        }
    } catch (_: Exception) {
        emptyMap()
    }

    private fun digest(input: InputStream): String {
        val hash = MessageDigest.getInstance("SHA-256")
        val stream = DigestInputStream(input, hash)
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (stream.read(buffer) != -1) { /* digest ciphertext in fixed-size blocks */ }
        return hash.digest().joinToString("") { "%02x".format(it) }
    }
}
