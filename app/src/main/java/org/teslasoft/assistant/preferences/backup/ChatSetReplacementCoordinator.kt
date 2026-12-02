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
import org.teslasoft.assistant.conversation.NewConversationCoordinator
import org.teslasoft.assistant.preferences.RenameJournal
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.ChatSetSourceGeneration
import org.teslasoft.assistant.preferences.chatdeletion.ChatDeletionCoordinator
import org.teslasoft.assistant.preferences.chatdeletion.ChatDeletionJournalRead
import org.teslasoft.assistant.preferences.chatdeletion.ChatDeletionJournalStore
import org.teslasoft.assistant.preferences.chatnavigation.ChatListIndex
import org.teslasoft.assistant.preferences.chatsearch.ChatSearchIndexManager
import org.teslasoft.assistant.preferences.generatedimages.GeneratedImageCatalogRebaseQueue

/**
 * The single boundary for "the authoritative chat set was replaced" (Phase 9.1).
 * [ChatRestoreManager] calls it; a future portable replace/import must reuse it
 * rather than scattering the same settle/rebase steps through an Activity.
 *
 * It owns two ordered halves of the replacement transaction that surround the
 * raw file swap the engine performs:
 *
 *  - BEFORE staging: [settleOrRefuse] blocks new chat reads/writes (the engine
 *    holds CHAT_LIST_LOCK and requires a restart) and refuses to start while any
 *    incompatible journal is still pending. It first SETTLES the recoverable
 *    ones by running their existing reconcilers — the same in-order,
 *    authority-checked, idempotent passes startup runs — then refuses with a
 *    typed reason if any is still pending or unreadable. It never silently
 *    clears an unexamined journal.
 *
 *  - AFTER the verified swap: [onAuthoritativeChatSetReplaced] stamps a new
 *    opaque source generation, invalidates the cached preference handles for the
 *    replaced names, and rebases every dependent store (Phase 9.3): Search is
 *    discarded and rebuilt from the new source, and the generated-image catalog
 *    is requeued for the restored chats while its rows, tombstones and locks are
 *    preserved.
 *
 * Search is intentionally NOT in the refuse set: it is derived and disposable,
 * so a pending Search update is subsumed by the post-swap rebuild rather than
 * blocking the restore.
 *
 * ENGINE-ONLY: reached only from [ChatRestoreManager], which itself has no
 * reachable caller until the approved restore UI exists.
 */
object ChatSetReplacementCoordinator {

    /** The recoverable state of the chat-deletion journal at refuse time. */
    enum class DeletionJournalState { SETTLED, PENDING, UNAVAILABLE }

    /** Why a chat-set replacement must not start yet. Each is a distinct,
     *  reportable cause; nothing collapses into a generic "busy". */
    enum class ReplacementBlock {
        /** A chat rename's memory re-point has not finished settling. */
        RENAME,

        /** A chat/folder deletion is still journaled and did not settle. */
        DELETION,

        /** The deletion journal is locked or unreadable, so it cannot be judged
         *  settled — the safe answer is to refuse, not to replace over it. */
        DELETION_UNAVAILABLE,

        /** A first-conversation commit is still journaled. */
        PENDING_CONVERSATION,

        /** A provisional (unsaved) conversation is still open; its chat-storage
         *  files would be swept by the wholesale replacement. */
        PROVISIONAL_SESSION;

        /** A short, cause-specific detail for the engine [ChatRestoreManager.Result]. */
        fun detail(): String = when (this) {
            RENAME -> "a chat rename is still being reconciled"
            DELETION -> "a chat deletion is still being finished"
            DELETION_UNAVAILABLE -> "the chat deletion journal is unavailable"
            PENDING_CONVERSATION -> "a new conversation's first save is still being finished"
            PROVISIONAL_SESSION -> "an unsaved new conversation is still open"
        }
    }

    /**
     * Pure refuse decision from the residual pending state after settling. The
     * checks run in a fixed order so a given mix of pending work always reports
     * the same, most-specific cause. Returns null when nothing blocks.
     */
    fun blockingReason(
        renamePending: Boolean,
        deletion: DeletionJournalState,
        pendingFirstCommit: Boolean,
        provisionalSession: Boolean
    ): ReplacementBlock? = when {
        renamePending -> ReplacementBlock.RENAME
        deletion == DeletionJournalState.UNAVAILABLE -> ReplacementBlock.DELETION_UNAVAILABLE
        deletion == DeletionJournalState.PENDING -> ReplacementBlock.DELETION
        pendingFirstCommit -> ReplacementBlock.PENDING_CONVERSATION
        provisionalSession -> ReplacementBlock.PROVISIONAL_SESSION
        else -> null
    }

    /**
     * Settle every recoverable pending operation, then decide whether the
     * replacement may proceed. Returns null to proceed, or the first blocking
     * cause. MUST run off the main thread (SQLCipher + chat-list reads).
     *
     * Settling runs the existing reconcilers — deliberately, so the pre-restore
     * state is coherent before its files are quarantined and replaced. They are
     * idempotent and defer (leave the journal pending) when the chat list is not
     * authoritative, which this method then reports as a refusal.
     */
    fun settleOrRefuse(context: Context): ReplacementBlock? {
        val appContext = context.applicationContext

        // Settle — best effort; each reconciler is idempotent and guards its own
        // authority. A throw here must not be read as "settled", so the residual
        // checks below decide, not these calls.
        try { RenameJournal.reconcile(appContext) } catch (_: Exception) { }
        try { ChatDeletionCoordinator.get(appContext).recover() } catch (_: Exception) { }
        val conversations = NewConversationCoordinator(appContext)
        try { conversations.recoverPendingCommits() } catch (_: Exception) { }
        try { conversations.settleStartupPlaceholder() } catch (_: Exception) { }

        return pendingBlockNow(appContext)
    }

    /**
     * The residual pending-operation check WITHOUT settling — read only. This is
     * what the replacement engine re-runs inside CHAT_LIST_LOCK, immediately
     * before quarantine, to close the window between [settleOrRefuse] (which runs
     * before staging) and acquiring the lock: a chat mutation that appeared in
     * that window — a journaled rename or deletion, a pending first commit, or a
     * newly created provisional conversation — is caught here and refuses the
     * restore instead of being swept. Every chat mutation takes CHAT_LIST_LOCK,
     * so while the engine holds it nothing new can appear; this only has to catch
     * what completed before the lock was taken. Safe to call while holding the
     * lock — it acquires no lock of its own beyond the SecurePrefs reads, which
     * are the established inner order.
     */
    fun pendingBlockNow(context: Context): ReplacementBlock? {
        val appContext = context.applicationContext
        val renamePending = try { RenameJournal.hasPending(appContext) } catch (_: Exception) { true }
        val deletion = deletionState(appContext)
        val conversations = NewConversationCoordinator(appContext)
        val pendingFirstCommit = conversations.hasPendingFirstCommit()
        val provisionalSession = conversations.hasProvisionalSession()

        return blockingReason(renamePending, deletion, pendingFirstCommit, provisionalSession)
    }

    private fun deletionState(context: Context): DeletionJournalState =
        when (val read = ChatDeletionJournalStore.get(context).read()) {
            is ChatDeletionJournalRead.Available ->
                if (read.entries.isEmpty()) DeletionJournalState.SETTLED else DeletionJournalState.PENDING
            ChatDeletionJournalRead.Unavailable -> DeletionJournalState.UNAVAILABLE
        }

    /**
     * Run the post-swap half of the transaction once the live set is verified
     * (Phase 9.1 steps 9–11): stamp a new source generation, evict the cached
     * preference handles for the replaced names, and rebase the dependent
     * stores. [restoredChatIds] are the stored ids the archive brought in.
     *
     * Returns whether the rebase is DURABLE. The caller must NOT clear the
     * restore journal on false. Search uses the durable source generation as a
     * serving fence, so failure to delete its disposable database does not leave
     * stale rows readable and does not hold the authoritative chat swap open.
     * Generated-image rescans are queued durably before their immediate attempt.
     *
     * The source-generation stamp and the generated-image retry queue gate
     * success because both are small durable writes. The dependent databases
     * themselves can be busy or unavailable and are retried after restart.
     */
    data class RebaseResult(
        val searchOk: Boolean,
        val generatedImagesOk: Boolean
    ) {
        val ok: Boolean get() = searchOk && generatedImagesOk

        fun detail(): String = when {
            !searchOk && !generatedImagesOk ->
                "search index and generated-image catalog could not be rebased"
            !searchOk ->
                "search index could not be rebased"
            !generatedImagesOk ->
                "generated-image catalog could not be rebased"
            else -> "rebase complete"
        }
    }

    fun onAuthoritativeChatSetReplaced(
        context: Context,
        restoredChatIds: Set<String>
    ): RebaseResult {
        val appContext = context.applicationContext

        // Step 9: a new opaque source generation marks the replacement committed.
        // Search compares its indexed generation with this durable fence before
        // serving anything, so stale rows are unusable even when their database
        // file is temporarily busy and cannot be deleted.
        val sourceGenerationAdvanced = runCatching {
            ChatSetSourceGeneration.advance(appContext) != null
        }.getOrDefault(false)
        if (!sourceGenerationAdvanced) return RebaseResult(false, false)

        // A message-deletion save kept from before the swap would overwrite a
        // restored chat; the restored set is the new authority.
        runCatching { org.teslasoft.assistant.preferences.ChatHistoryWriteOrder.shared.discardAll() }
        // Nor may a reply still being received with no screen write to it.
        runCatching { org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.discardAll() }
        runCatching { org.teslasoft.assistant.conversation.parallel.ParallelReplyRuns.discardAll() }
        // A hands-free conversation running with no screen held the replaced chat.
        runCatching { org.teslasoft.assistant.ui.activities.ChatSessionRegistry.chatSetReplaced() }
        runCatching { org.teslasoft.assistant.tts.api.PreservedVoiceAudio.chatSetReplaced(appContext) }
        // An interrupted conversation saved before the restore is not recovered into the restored chats.
        runCatching { org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryStore.chatsRemoved(appContext, null) }

        // Step 10: evict cached handles for every replaced name (the chat list
        // plus each restored chat's history and settings).
        runCatching { SecurePrefs.invalidateCache(replacedPrefNames(restoredChatIds)) }

        // Step 11: rebase dependent stores.
        // Search — derived: clear the stale journal and discard the index so the
        // next ensureReady rebuilds from the new source; no stale row survives.
        // A failed or throwing discard does not gate the restore: the source
        // generation stamped in step 9 already makes any surviving index rows
        // unservable, and Search rebuilds when it next sees the mismatch.
        runCatching {
            ChatSearchIndexManager.get(appContext).onAuthoritativeChatSetReplaced()
        }
        val searchOk = true
        // The conversation index is derived too: each chat is compared with it
        // message by message in the background, after this returns.
        org.teslasoft.assistant.conversation.index.ConversationIndexHooks.chatSetReplaced(appContext)
        // Chat-list details are what the chat list shows, so unlike Search they
        // are rebuilt here, from the restored chats, before the restore reports
        // that it is complete.
        ChatListIndex.prepareRestored(appContext, restoredChatIds)
        // Generated-image rows, tombstones and locks are preserved. Persist the
        // rescan request before attempting it so startup maintenance can retry a
        // temporarily unavailable catalog without holding the chat restore open.
        val catalogOk = runCatching {
            GeneratedImageCatalogRebaseQueue.enqueue(appContext, restoredChatIds)
        }.getOrDefault(false)
        if (catalogOk) runCatching { GeneratedImageCatalogRebaseQueue.retry(appContext) }

        return RebaseResult(searchOk, catalogOk)
    }

    /** The current source generation (0 when never stamped). Opaque; only its
     *  change across a restore is meaningful. */
    fun sourceGeneration(context: Context): Long =
        ChatSetSourceGeneration.current(context)

    /** The SecurePrefs handle names replaced by a restore: the chat list, plus
     *  each restored chat's history and settings. */
    private fun replacedPrefNames(restoredChatIds: Set<String>): Set<String> {
        val names = LinkedHashSet<String>()
        names.add("chat_list")
        for (id in restoredChatIds) {
            names.add("chat_$id")
            names.add("settings.$id")
        }
        return names
    }
}
