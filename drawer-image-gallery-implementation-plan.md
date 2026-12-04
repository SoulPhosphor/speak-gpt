# Drawer and Image Gallery Phased Implementation Plan

**Status:** Execution plan derived from the owner-approved specifications on `agent/update-drawer-plan`.

## Authority and execution contract

`drawer-design-spec.md` and `image-gallery-spec.md` are the source of truth for product behavior, hierarchy, exact visible wording, action order, icons, accessibility names, defaults, and acceptance behavior. This plan provides repository-specific sequencing and architecture; it does not supersede or paraphrase those specifications. If this plan conflicts with either specification, follow the specification.

This Phase 6 preparation was re-mapped after Phases 1-5 and the current `main` merge at integration commit `fcb11b2ba493796d394ab66472c197460ffd15da` (August 30, 2026). Each coding session must still fetch and start from the latest `agent/update-drawer-plan`, re-read both specifications and `CLAUDE.md`, and re-inspect the named call sites before editing. Do not copy line numbers from this plan. Preserve the specification files unchanged unless the owner separately changes the product decision.

Every phase below is intended to be one independently reviewable coding session/merge. A phase is complete only when its acceptance criteria and checks pass. An intermediate merge may leave a new destination dormant or retain legacy navigation, but it must never introduce a destructive bypass or expose an incomplete destructive action.

## Current repository map

| Concern | Current implementation and constraint |
| --- | --- |
| Launch/navigation | `MainActivity` still hosts `ChatsListFragment` and `PlaygroundFragment` through `activity_main.xml` and `bottom_menu.xml`. Keep it reachable as the rollback path until Phase 7. |
| Live chat | `ChatActivity` remains one activity per chat and now hosts Phase 5's provisional Chat/Playground lifecycle through `ConversationModeSelector` and `NewConversationCoordinator`. It also owns fragile streaming, voice/hands-free, TTS, composer, Includes, attachment, IME, and configuration-change state. The drawer must overlay this activity rather than rebuild or swap the live chat. |
| Chat navigation/storage | `ChatPreferences` remains authoritative for encrypted `chat_list` metadata and per-chat encrypted history/settings. Phase 2 added `ChatNavigationRepository`, stable folder UUIDs, `folder_id`, pinning, expansion state, and a complete lightweight `ChatNavigationSnapshot`. `storedChatId` preserves legacy ID fallback. All list mutations serialize through `CHAT_LIST_LOCK`; storage-health failures must never become an empty list. |
| Existing search | `ChatsListFragment` currently filters only chat names with a case-insensitive arbitrary substring check. It neither searches message bodies nor supports Whole Words/Match Case. Phase 6 replaces this behavior; it must not be copied as the new matching policy. |
| New conversations | Phase 5 added `ConversationMode`, `PendingConversationState`, and `NewConversationCoordinator`; a blank provisional conversation becomes discoverable only after its first committed user action. New Chat in the drawer must reuse that exact path. |
| Generated images/gallery | Phases 1 and 4 added the SQLCipher `GeneratedImageCatalogStore`, stable image UUID/asset resolution, safe backfill/reconciliation, `ImageGalleryActivity`, `GeneratedImageGalleryAdapter`, selection/lock/delete flows, and viewer/save/avatar integration. Phase 6 only wires the destination. |
| Deletion | Phase 3 added `ChatDeletionCoordinator`, `ChatDeletionJournal`, policy models, and `ChatDeletionRequestCoordinator`; reachable legacy paths route through the image-safe coordinator. Folder deletion in Phase 6 must submit one stable aggregate target to it. |
| Shared UI | Phase 4 added the reusable `CompactActionPopup` and shared three-action dialog treatment. Phase 6 reuses them, adds the shared folder name-entry treatment, and records all new drawer/Search styles in `ui-style-guide.md`. Do not extend the parked AMOLED work. |
| Verification | `.github/workflows/android-checks.yml` runs `./gradlew --no-daemon test`, `assembleDebug`, and `assembleDebugAndroidTest`. Instrumentation execution requires an arm64 device; CI compiles those tests but does not run them. |

## Merge order

1. Durable generated-image catalog and safe asset lifecycle.
2. Lightweight chat/folder organization metadata.
3. Unified image-safe chat and folder deletion.
4. Image Gallery and shared compact management UI.
5. Blank-conversation Chat/Playground mode and first-commit lifecycle.
6. Full-width drawer, folders, flat chat rows, and Search.
7. Launcher/navigation cutover, recovery, and end-to-end hardening.

## Changes that must not be split across merges

- Do not register completed images in a catalog without also making message deletion/catalog cleanup preserve active catalog assets. Otherwise deleting a message can silently destroy an image the new catalog promises to retain. Phase 1 owns both changes.
- Do not expose Gallery Delete, bulk delete, chat `Delete All`, or folder image deletion without the same-merge lock re-read and missing-image chat renderer. A stale request must never bypass Lock, and an intentionally removed shared file must never crash or erase historical messages.
- Do not migrate only some currently reachable chat-deletion entry points. The setting, decision policy, three-action dialog, ownership query, lock veto, legacy swipe/bulk/current-chat wiring, and deterministic storage coordinator ship together in Phase 3. Until then, no new `Delete All` action is exposed.
- Do not split nonempty folder deletion between removing the folder record and removing its member chat-list rows. The visible hierarchy mutation must be one committed metadata operation; the deletion journal may finish safe cleanup afterward. If the aggregate image-choice step is cancelled, no mutation may have begun.
- Do not hide the Chat/Playground selector or start a network request before the first user turn and chosen mode have crossed the same durable commit boundary. Typed, voice/hands-free, `/imagine`, and Playground Run entry paths must share that rule.
- Do not expose message-body Search until the encrypted FTS index, Unicode/token-prefix verifier, write/delete/rename/restore synchronization, stale-result suppression, exact-message navigation, and rebuild/recovery path ship together. A title-only or silently partial intermediate Search is not an acceptable merge state.
- Do not change ordinary launch to a blank chat or remove the old bottom navigation until the drawer can reach Image Gallery, folders/chats, Search, Settings, and New Chat, and saved Playground-mode conversations can reopen correctly. Phase 7 is the activation gate.

---

## Phase 1 — Durable generated-image catalog and safe asset lifecycle

### Goal

Make every successfully completed generated image a durable, uniquely indexed asset with conservative legacy backfill, while ensuring existing message cleanup cannot destroy a catalog-owned image and missing files render safely in chat. This is the non-UI foundation for all gallery and image-aware deletion work.

### Dependencies/prerequisites

- No earlier phase.
- Re-read `image-gallery-spec.md` Sections 1, 6-8, 13, and 15 and the image-generation lifecycle rules in `image-generation-rebuild-plan.md`.
- Confirm the current completion paths in `ImageGenerationJobRegistry` and `ChatActivity`; both attached-screen and detached-screen completion must converge on the same registration operation.

### Files/components likely involved

- `app/src/main/java/org/teslasoft/assistant/imagegen/GeneratedImageMetadata.kt`
- `app/src/main/java/org/teslasoft/assistant/imagegen/ImageGenerationJobRegistry.kt`
- `app/src/main/java/org/teslasoft/assistant/imagegen/GeneratedImageFiles.kt`
- `app/src/main/java/org/teslasoft/assistant/util/GeneratedImageStorage.kt`
- `app/src/main/java/org/teslasoft/assistant/util/AtomicFileWriter.kt`
- `app/src/main/java/org/teslasoft/assistant/preferences/ChatPreferences.kt`
- `app/src/main/java/org/teslasoft/assistant/ui/adapters/chat/ChatAdapter.kt`
- New package such as `preferences/generatedimages/` containing `GeneratedImageCatalogRecord`, `GeneratedImageCatalogDb`, `GeneratedImageCatalogStore`, `GeneratedImageAssetResolver`, and `GeneratedImageCatalogBackfill`
- `SecurePrefs`, `DatabaseKeys`, `CorruptionErrorHandlers`, `SnapshotRegistry`, and `MainApplication` as required by the selected repository storage-health pattern
- Image-generation/catalog unit and instrumentation tests

### Implementation instructions

1. Add a versioned catalog behind a narrow `GeneratedImageCatalogStore` API. Use an independent SQLCipher database/key following the existing `MemoryStore`/`DatabaseKeys` health conventions because the required origin/last-known chat name is user data. Do not put full prompts, message bodies, or image bytes in the index. Treat locked, corrupt, or unavailable catalog storage as an explicit failure state, never as an empty gallery.
2. Store the fields required by `image-gallery-spec.md` Section 8. Make `imageId` the primary identity, index `fileHash`, `createdAt`, and `originChatId`, and allow origin/message identity to be null when legacy provenance is genuinely unknown. Enforce idempotent upsert by `imageId`. For legacy records without a usable ID, deduplicate conservatively by the strongest available tuple (file identity plus stored creation/provenance), not by whichever chat is currently open. Two separate generations that happen to produce identical bytes must not be collapsed merely because the content hash matches. The store may retain an internal non-active deletion tombstone/journal keyed by `imageId` so chat rendering can distinguish an explicitly deleted catalog image from never-cataloged legacy metadata; tombstones are not active gallery items.
3. Stop treating the content hash as the sole physical identity for new outputs. Give each new stable `imageId` its own canonical catalog file path (while retaining `fileHash` for integrity/legacy lookup), or provide an equivalent reference-counted asset layer with the same per-`imageId` deletion semantics. Add one `GeneratedImageAssetResolver` used by chat, gallery, viewer, and deletion: resolve catalog-managed metadata by `imageId`/catalog path first and use the existing hash-named path only as a legacy fallback. This prevents two independently generated but byte-identical images from becoming destructively coupled, while copied messages carrying the same `imageId` still share one item.
4. Change successful generation finalization into one operation with this order: allocate the stable `imageId`; validate/decode metadata; atomically write a temporary file and rename it into the generated-images directory using the existing atomic-file utility and canonical identity above; synchronously insert/upsert the catalog record; only then publish `Terminal.Complete` to the visible or detached chat path. Capture stable origin chat ID/name when the job starts, not from mutable current-screen state when it finishes. Failed, cancelled, or catalog-failed jobs never create an active record. If catalog insertion fails, remove only a newly created unshared file and surface a terminal failure; never delete a pre-existing legacy/shared file another record/reference may use.
5. Keep `GeneratedImageMetadata` on the chat message. The catalog supplements it; it does not replace it. Use the generated `imageId` consistently across the terminal result, catalog record, resolver, and message metadata. Preserve the current one-terminal-state and screen-detach behavior.
6. Add a catalog rename hook to the successful stable-ID chat rename transaction. Update `origin/last-known chat name` only for records whose `originChatId` matches the renamed chat. A copied/reference-only chat must not change ownership or labels. A failed chat rename must not update catalog labels.
7. Make `GeneratedImageFiles.deleteIfUnreferenced` remain conservative and additionally refuse to remove a file represented by any active catalog item. It may continue cleaning truly unregistered legacy or failed-job orphans. Do not weaken its authoritative-history checks and do not turn it into explicit Gallery Delete.
8. Render the specification's missing-image state in `ChatAdapter` when the shared resolver reports an explicit-deletion tombstone or when complete generated-image metadata resolves to absent bytes. An active catalog record is authoritative for catalog-managed `imageId`; a tombstoned ID must not fall back to still-present shared/legacy bytes. Use hash-path fallback only when no catalog/tombstone knowledge exists for genuine legacy data. Reuse the existing missing/cancel icon resource only if it matches the specified X-circle treatment; otherwise add the correct Material asset. Preserve the message and metadata and expose the exact accessibility state from the specification. This renderer must not reuse failure/retry UI.
9. Implement a resumable, idempotent legacy backfill off the main thread. Scan only authoritative chat histories, accept only complete metadata with an existing file, prefer stored `imageId`/`fileHash`/`createdAt`, default to unlocked, and record ownership only when the source chat can be established. Skip a locked/corrupt chat without guessing. Multiple legacy records may temporarily share a hash-named physical file, but remain distinct when their stable IDs prove they were distinct generations. Record migration progress/version so startup or first-gallery access can resume after interruption without duplicating items. Do not block normal chat startup on a full-history scan.
10. Add recovery/reconciliation for `catalog row -> missing file`, tombstone/shared-file reference counts, and `uncommitted temp file` states. Reconciliation may remove an invalid active gallery row or finish a journaled operation, but must not delete a locked valid asset or manufacture ownership.

### Explicit non-goals

- No Image Gallery activity, grid, controls, viewer changes, lock UI, or gallery delete action.
- No chat-delete setting or `Delete All` choice.
- No change to provider adapters, prompt behavior, image summaries, or user-uploaded attachments.
- No broad backup/export redesign and no copying full generated-image bytes into chat backups as incidental work.

### Acceptance criteria

- A completed attached-screen or detached-screen generation produces one durable file, one catalog record, and one message metadata record sharing the same stable `imageId`.
- Failed, cancelled, file-write-failed, or catalog-write-failed generation produces no active gallery record or phantom completion.
- Copying a chat/message and rerunning backfill does not duplicate the catalog item or transfer ownership.
- Renaming the origin chat updates its catalog label; deleting or renaming a referencing copy does not.
- Deleting a message cannot remove an active catalog asset; unregistered orphan cleanup remains fail-safe.
- Independently generated byte-identical images remain independently manageable, while copied references with the same `imageId` remain one item.
- A missing referenced file produces the specified chat placeholder without deleting metadata or crashing.
- Legacy backfill is idempotent, skips absent files, leaves ambiguous ownership null, and never treats unreadable storage as empty.

### Tests/build checks

- Add focused tests such as `GeneratedImageCatalogIdentityTest`, `GeneratedImageCatalogBackfillTest`, `GeneratedImageRegistrationTest`, `GeneratedImageCatalogRenameTest`, and `GeneratedImageFilesCatalogProtectionTest`.
- Add an arm64 instrumentation suite for SQLCipher create/reopen/migration, interrupted registration/reconciliation, and lock/corruption health behavior; CI must at least compile it.
- Extend `GeneratedImageMetadataTest`, `GeneratedImageStorageTest`, and source/adapter contracts for the placeholder.
- Run focused JVM tests during development, then the phase gate: `./gradlew --no-daemon test assembleDebug assembleDebugAndroidTest`.
- Manually verify one attached completion, one completion after leaving the chat, a missing-file message, and a process restart during/after catalog insertion on an arm64 device.

---

## Phase 2 — Lightweight chat and folder organization metadata

### Goal

Create the stable, encrypted, lightweight navigation model used by the drawer, Search, and coordinated folder deletion without changing visible navigation yet.

### Dependencies/prerequisites

- Phase 1 merged.
- Re-read `drawer-design-spec.md` Sections 4 and 7 and its existing safety rules.
- Preserve the current stable chat-ID and storage-health work in `ChatPreferences`; legacy entries without `id` still use `storedChatId` without destructive eager rewriting.

### Files/components likely involved

- `app/src/main/java/org/teslasoft/assistant/preferences/ChatPreferences.kt`
- `app/src/main/java/org/teslasoft/assistant/preferences/Preferences.kt` and/or `GlobalPreferences.kt`
- New `preferences/chatnavigation/` models and `ChatNavigationRepository`
- `ChatStorageHealth`, `SecurePrefs`, `SnapshotRegistry`, and existing preference test helpers
- New pure sort/name-policy/index-projection tests

### Implementation instructions

1. Define typed lightweight models for `FolderRecord`, `ChatNavigationItem`, and a complete `ChatNavigationSnapshot`. Include only stable identity and display/order metadata required by the specifications; never include full messages or previews.
2. Store folder records as versioned JSON in the same encrypted `chat_list` preferences file as the chat-list `data` key. Store nullable `folder_id` on each existing chat metadata map. This allows a future folder-plus-member-list removal to update the folder catalog and chat-list rows in one synchronous `SharedPreferences.Editor.commit()` while holding `CHAT_LIST_LOCK`. Existing rows with no `folder_id` are naturally unfiled.
3. Give each folder a UUID independent of its name. Centralize trimmed, blank, and case-insensitive duplicate validation in a pure `FolderNamePolicy`; UI dialogs in Phase 6 must call this policy rather than duplicate it. New folders are empty and unpinned. Never key membership by display name.
4. Add repository mutations for create, rename, folder pin/unpin, chat move/unfile, and chat pin/unpin. Hold `CHAT_LIST_LOCK`, perform authoritative reads, use synchronous commits for user-visible metadata mutation, and return typed success/failure results. Moving or pinning must not touch history, settings, timestamps, memory, Includes, or generated-image data.
5. Persist the top-level Folders expansion flag and per-folder expansion flags separately as presentation preferences keyed by stable folder ID. Removing a folder should clean its expansion key after the durable organization mutation. Missing expansion keys receive the specification defaults; never encode expansion in chat content.
6. Build the full hierarchy projection from `getChatListResult(context, includeFirstMessage = false)` plus folder records. Implement deterministic locale-aware/case-insensitive folder ordering, existing timestamp ordering for chats, pinned-chat de-duplication from folder/unfiled rows, and preservation of retained folder membership while pinned. Return the complete accessible set rather than an arbitrary page.
7. Preserve explicit storage health. Corrupt folder JSON must be backed up/reported using the repository's encrypted corruption pattern and must block folder mutation; it must not cause chat-list data to be overwritten or silently interpreted as “no folders.” Provide an idempotent schema migration/version marker, but do not guess assignments.
8. Provide a batch metadata primitive for Phase 3 that can remove a supplied set of chat rows and, optionally, one validated folder record in a single `chat_list` preferences commit. The primitive must verify the folder's current membership under the lock instead of trusting a stale UI list.

### Explicit non-goals

- No drawer, folder accordion, folder dialogs, Search screen, or flat row UI.
- No chat history scan, preview/snippet derivation, memory processing, or companion-image decoding.
- No Projects, nested folders, folder-specific AI settings, or altered chat semantics.
- No deletion confirmation UI or image deletion yet.

### Acceptance criteria

- Existing chats appear in a complete snapshot as unfiled with their existing stable IDs, order, and pin state.
- Empty folders persist; folder rename preserves ID and membership; one chat can have at most one folder ID.
- Folder and chat pin states remain independent, and a pinned folder never changes child chat pin state.
- A pinned assigned chat occurs only in the pinned projection and returns to its retained folder after unpin.
- Create/rename/move/pin operations neither read nor rewrite a conversation history nor change last-used timestamps.
- Folder and chat-list metadata can be removed together in one guarded commit, and a failed/non-authoritative read causes no write.

### Tests/build checks

- Add `FolderNamePolicyTest`, `ChatNavigationRepositoryTest`, `ChatNavigationProjectionTest`, `ChatFolderMigrationTest`, and storage-health/failed-commit tests using `FakeSharedPreferences` or Robolectric as appropriate.
- Cover pinned-first alphabetical folder ordering, ordinary chat ordering, no duplicate pinned rows, stable-ID rename, empty folders, unfiled legacy rows, stale folder membership, and corrupted folder JSON.
- Add a hot-path/source contract proving the snapshot calls `includeFirstMessage = false` and does not call `getChatByIdResult`.
- Run `./gradlew --no-daemon test assembleDebug assembleDebugAndroidTest`.

---

## Phase 3 — Unified image-safe chat and folder deletion

### Goal

Replace every currently reachable chat deletion path with one catalog-backed decision and execution coordinator, add the app-wide image choice setting and shared three-action dialog, and make lock/ownership enforcement impossible to bypass. This phase deliberately ships as one safety boundary.

### Dependencies/prerequisites

- Phases 1-2 merged.
- Re-read `image-gallery-spec.md` Sections 5.4, 6, and 9-12 and `drawer-design-spec.md` Section 4.8. Use the specification files directly for every message and action label.
- Before editing, run `rg` for every `deleteChat`, `deleteChatById`, swipe delete, bulk delete, and `ChatDeleteDialog` call site on the current integration commit.

### Files/components likely involved

- `app/src/main/java/org/teslasoft/assistant/ui/util/ChatDeleteDialog.kt`
- New `ChatDeletionPolicy`, `ChatDeletionCoordinator`, `ChatDeletionJournal`, and deletion result models
- `ChatPreferences.kt` and Phase 2 `ChatNavigationRepository`
- Phase 1 `GeneratedImageCatalogStore` plus a narrow explicit asset-deletion operation
- `ChatActivity.kt`, `ChatsListFragment.kt`, `ChatListAdapter.kt`, `EditChatTitleDialog.kt`, and any other current delete callers found by audit
- `ImageGenerationSettingsActivity.kt` and `activity_image_generation_settings.xml`
- New shared three-action dialog layout/style, strings, `ui-style-guide.md`, and `ui-style-guide.md` (screen coverage section)

### Implementation instructions

1. Add the exact app-wide setting at the bottom of Image Generation settings using the existing shared toggle-row pattern. Default it safely for old installs and new installs. Its value changes the confirmation choices only; no low-level observer may auto-delete images when the toggle flips.
2. Separate pure policy from UI and storage. `ChatDeletionPolicy` should accept a stable target set, setting value, and catalog-derived ownership/lock counts and return the required dialog variant and allowed decisions. `ChatDeletionCoordinator` should perform authoritative preflight, request the UI decision, and execute it. `ChatPreferences` and catalog/file stores remain deterministic and show no dialogs.
3. Query owned images by `originChatId` from the catalog. Do not scan chat messages to infer ownership and do not include images merely referenced by the target chats. Unknown-origin legacy records are never claimed for destructive `Delete All`.
4. Extend the shared dialog system with a readable adaptive/stacked three-action variant that preserves the specification's exact cancel-first action order. Update `ChatDeleteDialog` to render ordinary, keep-images, and three-choice states from the policy. Document the shared variant in `ui-style-guide.md` and its consumers in `ui-style-guide.md` (screen coverage section).
5. Implement single-chat, multi-chat, and folder deletion targets. Resolve every confirmation, including the folder's initial warning and any aggregate image choice, before writing a deletion journal or changing metadata. Re-read target membership and image lock state immediately before commit.
6. For a folder target, use Phase 2's single metadata commit to remove the validated folder record and all current member chat-list rows together. For any target, write a recoverable journal first, remove the visible chat-list rows (and folder when applicable) synchronously, then perform per-chat encrypted history/settings/summarizer/Includes cleanup and the chosen image cleanup off the UI thread. A cleanup failure keeps the journal and logs/surfaces failure; it must not recreate a partially removed visible hierarchy. Extra retained bytes are the safe failure mode.
7. For `Delete Chat Only` or the setting-Off path, leave catalog records/assets intact and retain their last-known origin chat names. For `Delete All`, call an explicit catalog deletion operation that re-reads each row and Lock flag under the catalog transaction, deletes only unlocked records owned by the target IDs, and never calls or weakens `deleteIfUnreferenced`. Mark the deleted `imageId` non-active/tombstoned before or as part of the journaled operation so its historical messages resolve to the placeholder. Remove physical bytes only when no other active catalog identity shares that legacy/reference-counted file. If a file delete fails, keep/reconcile the operation and report incomplete cleanup without exposing a phantom active gallery item. If bytes disappear before row cleanup finishes, the Phase 1 resolver/placeholder and journal recovery keep the app coherent.
8. Route all reachable current paths through the coordinator in this same merge: current-chat overflow, legacy swipe, legacy bulk selection, edit-dialog delete, and any other UI call found by the audit. Remove or make internal/deprecated UI-facing direct deletion helpers so new callers cannot casually bypass policy. Add a source-contract test that permits direct low-level deletion only inside the coordinator/storage layer.
9. Add dynamic Pin/Unpin at the top of the current saved chat overflow using the existing `ChatPreferences`/Phase 2 pin state. Omit it for an unsaved chat. Keep all existing overflow actions and order beneath it as required by the specification.
10. Reconcile incomplete journals at safe startup/resume points. Recovery must re-check Lock before any image removal, must be idempotent, and must never interpret inaccessible catalog/chat storage as permission to delete.

### Explicit non-goals

- No Image Gallery screen or gallery selection UI.
- No drawer/folder management UI; only the batch/folder target and tests needed for the later surface.
- No change to explicit message deletion beyond the catalog protection already completed in Phase 1.
- No automatic deletion triggered merely by enabling the setting.

### Acceptance criteria

- The complete setting/owned-images/locked-images policy matrix matches `image-gallery-spec.md` Sections 9-10, including exact wording and action order.
- A chat with no owned images receives the ordinary confirmation; reference-only images do not create ownership warnings.
- Cancel performs no mutation. `Delete Chat Only` preserves every catalog asset. `Delete All` removes only currently unlocked assets originally owned by the target chats.
- Lock wins over stale single, multi, folder, and journaled deletion requests.
- Every currently reachable legacy and current delete UI uses the same coordinator; no swipe or bulk bypass remains.
- Folder metadata and all member chat rows disappear in one visible metadata commit only after all required choices; cancelling the aggregate image step leaves everything untouched.
- Interrupted cleanup is idempotently recoverable and fails toward retained images/data rather than unconfirmed destruction.
- Current-chat Pin/Unpin is saved-only, first in the overflow, and consistent with the lightweight index.

### Tests/build checks

- Add table-driven `ChatDeletionPolicyTest` for setting Off/On, zero/owned/reference-only images, some/all locked, single/multi/folder targets, and every decision.
- Add `ChatDeletionCoordinatorTest`, `ChatDeletionJournalTest`, `ImageLockDeletionVetoTest`, `FolderDeletionAtomicMetadataTest`, and `ChatDeletionCallSiteContractTest`.
- Add arm64 instrumentation coverage for real encrypted chat-list commits plus SQLCipher catalog lock re-check and interrupted journal recovery.
- Manually exercise every reachable delete path on the legacy screen, current overflow, and a test-created folder; verify another chat's shared reference becomes the specified placeholder only after explicit image deletion.
- Run `./gradlew --no-daemon test assembleDebug assembleDebugAndroidTest`.

---

## Phase 4 — Image Gallery and shared compact management UI

### Goal

Build the complete generated-image gallery on the catalog and deletion primitives, including presentation preferences, viewer/save flow, avatar derivation, lock management, and selection/bulk deletion. Register the destination but do not add a temporary non-spec navigation entry; the drawer connects it in Phase 6.

### Dependencies/prerequisites

- Phases 1-3 merged and their migration/journal recovery green.
- Re-read all of `image-gallery-spec.md`, especially Sections 3-6, 13-15.
- Inspect the current `ProfileImagesActivity`, `ProfileImageGalleryAdapter`, `ProfileImageFramingActivity`, `ProfileImageStore`, and `ImageBrowserActivity` immediately before implementation; reuse their current patterns rather than this plan's snapshot.

### Files/components likely involved

- New `ImageGalleryActivity`, `GeneratedImageGalleryAdapter`, gallery view-state/presentation-preferences classes, and layouts
- `AndroidManifest.xml`, `strings.xml`, styles, dimensions, and Material icon resources
- Phase 1 `GeneratedImageCatalogStore` and Phase 3 explicit image-deletion API
- `ImageBrowserActivity.kt` / `activity_imageview.xml`
- `ProfileImageFramingActivity.kt`, `ProfileImageStore.kt`, and framing-session utilities
- New shared `CompactActionPopup`/theme overlay
- `ui-style-guide.md`

### Implementation instructions

1. Create a dedicated full-screen gallery activity using the shared action-bar family. Build its normal/selection top-bar and bottom action behavior from the current Profile Images management pattern. Add only the exact sort, columns, labels, Select, and deletion controls specified; read all strings/defaults/order directly from the specification.
2. Persist sort, 2/3/4 column choice, and Show Labels app-wide in a typed presentation-preferences class. Preserve them independently of activity state. Save/restore the `GridLayoutManager` position/anchor around viewer launches and recreation so returning does not jump to the top.
3. Query the lightweight catalog off the main thread and submit stable-ID rows to a `RecyclerView`/`GridLayoutManager`. Sort only by catalog `createdAt` with an `imageId` tie-breaker for deterministic equal timestamps. Use Glide or the repository's current image loader with bounded thumbnail requests; full-resolution decode belongs only in the viewer. Reset every image, label, lock, selection, enabled, alpha, listener, tint, and visibility field on bind/recycle.
4. Add one centrally styleable `CompactActionPopup`/theme pattern and use it for the gallery long-press menu. Document it in `ui-style-guide.md`; Phase 6 must reuse the same component for chat/folder menus. Do not create screen-local popup colors/backgrounds.
5. Implement short press by extending `ImageBrowserActivity` with a catalog-backed generated-image input. Preserve existing viewer actions. Add/use the specified lower-right Save Image action and existing `ACTION_CREATE_DOCUMENT` path without passing raw private paths to another app.
6. Implement `Go to Chat` from durable `originChatId`, verifying the chat still exists in the authoritative lightweight index. Pass `imageId`/origin message identity for best-effort positioning, but opening the correct chat is the minimum. Do not guess by name when the origin is gone.
7. Implement `Add to Avatar Gallery` as an internal app-private source session for `ProfileImageFramingActivity`. Resolve the selected catalog asset, copy/read it into the existing framing temporary workflow without a document picker, and persist only the framed derivative through `ProfileImageStore`. Never give the editor permission to overwrite the generated original. Reject stale/missing catalog assets safely.
8. Implement durable Lock/Unlock and a lock badge independent of labels. All selectability and menu availability are projections of the latest catalog state. Single and bulk delete must use Phase 3's explicit asset operation and re-read Lock at execution; they leave all messages/metadata untouched so Phase 1 renders placeholders.
9. Implement selection mode exactly from the specification: locked items remain visible but unselectable, count/action state stays live, confirmation occurs before deletion, and normal long-press behavior is suspended. Refresh the catalog after completion and exit selection mode without retaining stale IDs.
10. Register the activity in `AndroidManifest.xml`. Do not add it to Settings or legacy bottom navigation as a temporary shortcut; Phase 6 supplies the approved drawer placement.

### Explicit non-goals

- No drawer row or navigation restructuring.
- No change to generated-image providers, chat message content, profile-image deletion rules, or uploaded image handling.
- No five-column option, paging/Load More UI, folders/tags for images, or gallery search.
- No exact-message scrolling if it would require risky chat lifecycle changes; retain the durable identity for a later safe enhancement.

### Acceptance criteria

- Every control, default, menu order, dialog, label placement, Lock rule, and accessibility name matches `image-gallery-spec.md` Sections 3-6 and 14.
- Gallery startup queries only the catalog; it does not parse all histories or decode full-resolution images.
- Presentation settings and the prior visible position survive viewer round trips and recreation.
- Duplicated references display one item; missing active files are reconciled out of the grid.
- Go to Chat uses stable origin identity and is unavailable after origin deletion.
- Avatar framing creates a separate normal profile-image asset and leaves the generated source byte-for-byte unchanged.
- Single and bulk deletion re-read Lock, remove only eligible assets/catalog items, and preserve historical messages.
- Fast recycling cannot leak thumbnails, labels, badges, selection, or enabled state.

### Tests/build checks

- Add `ImageGalleryPresentationPreferencesTest`, `ImageGallerySortTest`, `ImageGallerySelectionTest`, `ImageGalleryActionPolicyTest`, and adapter bind/reset contracts.
- Add Robolectric/activity tests for normal-selection transitions, persisted controls, viewer result/scroll restoration, locked stale selection, and unavailable origin chat.
- Add framing integration tests proving source immutability and ordinary `ProfileImageStore` output.
- Manually test large collections at 2/3/4 columns, labels on/off, fast scroll, rotation/recreation, viewer save, avatar framing, locking, and stale deletion.
- Run `./gradlew --no-daemon test assembleDebug assembleDebugAndroidTest`.

---

## Phase 5 — Blank-conversation Chat/Playground mode and first-commit lifecycle

### Goal

Introduce one reusable pending/new-conversation lifecycle that defaults to Chat, supports the specification's pre-send Chat/Playground selector without losing composer state, and saves the chosen mode only when the first user action is durably committed. Existing launcher/navigation remains in place until Phase 7.

### Dependencies/prerequisites

- Phases 1-4 merged.
- Re-read `drawer-design-spec.md` Sections 3, 8, and 13 plus the gallery specification's saved/unsaved overflow rules.
- Inspect the latest `AddChatDialogFragment`, `ChatActivity` typed/voice/image send paths, `NewChatProviderRestore`, `Preferences`, and `PlaygroundFragment`. Preserve recent send-preparation, Includes, voice, and provider-restore fixes.

### Files/components likely involved

- New `NewConversationCoordinator`, `PendingConversationState`, `ConversationMode`, and first-commit transaction/journal
- `AddChatDialogFragment.kt`, `ChatPreferences.kt`, `Preferences.kt`, and `NewChatProviderRestore.kt`
- `ChatActivity.kt` and `activity_chat.xml`
- `PlaygroundFragment.kt` plus an extracted reusable request/controller/state component
- New shared segmented-selector view/style/resources
- `ui-style-guide.md`
- Existing new-chat/provider/send-ordering tests plus new lifecycle tests

### Implementation instructions

1. Extract the current new-chat initialization (stable ID allocation, default setting copy, provider restore, persona/activation/lore defaults, placeholder naming) from `AddChatDialogFragment` into `NewConversationCoordinator`. Both the legacy Add Chat entry and later drawer/launcher entries must call the same coordinator. Do not introduce a second provider/settings initialization path.
2. Represent a blank conversation with a stable provisional UUID and the existing per-chat `settings.<id>` / `chat_<id>` stores, but do not insert a saved row into `chat_list` until the first user turn commits. Persist only enough pending-session identity/mode/panel state to survive normal activity recreation/process restoration, and clean abandoned provisional stores through an explicit idempotent cleanup path. Opening/closing navigation must never create another pending ID by itself.
3. Add a versioned `ConversationMode` metadata field. Missing mode on every legacy saved chat means Chat. A provisional new conversation always starts Chat regardless of previous global or last-chat mode. Once saved, the selected mode is durable and controls how that chat reopens.
4. Add the shared accessible segmented selector beneath the existing chat header and above the content host, following `drawer-design-spec.md` Section 3 exactly. Centralize styles/dimensions/animation and document the pattern. Animation is visual only; selection state changes immediately.
5. Keep the Chat panel and Playground panel in the same `ChatActivity`/`FragmentActivity` host. Add/hide existing view/fragment instances rather than destroying/recreating them on each pre-send switch, so draft text, pending attachments, Includes, model/provider, composer expansion, Playground input/output, and panel state remain intact. Do not add another IME/inset owner to `ChatActivity`.
6. Extract Playground request construction/execution from `PlaygroundFragment` into a reusable controller/runner used by both the legacy host and the new panel. Preserve its current provider/model, system message, logit-bias, tokenize, stop, report, streaming-output, and error semantics. Add only the callbacks/state persistence needed to participate in the pending-conversation commit; do not fork a second request implementation.
7. Refactor the first-user-turn boundary so all entry paths use one `commitPendingConversation` result before clearing UI or starting network work. This includes normal prepared typed turns, voice/hands-free submissions, `/imagine`/tool-triggering user turns, and Playground Run. The transaction must synchronously validate storage health, persist the chosen mode and first user payload/state, and add the chat-list row under `CHAT_LIST_LOCK` with a journal/rollback strategy. Only `OK` hides the selector, clears committed draft/includes, updates timestamps, and dispatches the request. A pre-commit failure leaves the selector and user state intact and must not send or duplicate the turn.
8. Preserve the current prepared-turn capacity/capability checks: they still happen before commit where they currently protect a send. Ensure `saveSettings()` failure is no longer ignored for a pending first turn. Repeat/recovery must not append the same first message twice.
9. Omit saved-chat-only actions, including Pin/Unpin and drawer-row management, while provisional. After commit, refresh the activity's durable identity/state without recreating it or interrupting an already-started stream.

### Explicit non-goals

- No ordinary-launch cutover and no removal of the legacy Playground/Chats tabs.
- No drawer UI; Phase 6 wires New Chat to this coordinator.
- No new Playground tools, changed request payloads, chat-style Playground transcript, or provider behavior.
- No in-place swapping between two saved chats.

### Acceptance criteria

- Every genuinely new blank session defaults to Chat, shows the selector, and has no saved chat row or Pin/Unpin action.
- Switching modes preserves all state listed in `drawer-design-spec.md` Section 3.3 and survives recreation.
- Every first-user entry path hides/locks the selector only after durable commit and starts no request on pre-commit failure.
- The first commit creates exactly one saved chat with one stable ID and durable mode; retry/recovery creates no duplicate row or message.
- Saved legacy chats open as Chat without migration prompts. Saved Playground-mode chats reopen in Playground without showing the selector.
- Existing Chat and Playground request/provider semantics and new-chat setting-copy/provider-restore behavior remain green.

### Tests/build checks

- Add `PendingConversationCommitTest`, `ConversationModeMigrationTest`, `NewConversationCoordinatorTest`, `FirstTurnEntryPointContractTest`, and transaction/journal recovery tests.
- Extend `NewChatSettingCopyTest`, `NewChatProviderRestoreTest`, `ChatRequestOrderingSourceTest`, and relevant Includes/voice/image-generation tests.
- Add Robolectric tests for selector state, view preservation across Chat/Playground switching, recreation, pre-commit failure, saved-mode reopen, and unsaved overflow omission.
- Manually test typed text with attachments/Includes, voice/hands-free, `/imagine`, Playground Run/Stop, configuration changes, process restoration, and a forced encrypted-preferences commit failure.
- Run `./gradlew --no-daemon test assembleDebug assembleDebugAndroidTest`.

---

## Phase 6 — Full-width drawer, folders, flat chat rows, and Search

### Goal

Build the complete drawer over the live `ChatActivity` and ship the owner-approved encrypted full-text Search system with token-prefix/Whole Words/Match Case behavior, exact-message results, synchronization, and recovery. Retain legacy `MainActivity` navigation as a fallback until Phase 7; do not perform the launcher cutover here.

### Dependencies/prerequisites

- Phases 1-5 merged.
- Start from the latest `agent/update-drawer-plan` containing the current `main` merge and the Phase 5 selector. Re-read all of `drawer-design-spec.md`, especially its newly owner-approved Sections 5-7 and Search acceptance items, plus the gallery specification's drawer/menu/deletion sections.
- Confirm `ImageGalleryActivity`, `NewConversationCoordinator`, `ChatDeletionCoordinator`, and `ChatNavigationRepository` are independently functional before adding their drawer entry points.
- Treat `ChatPreferences`/`SecurePrefs` chat histories as authoritative. The Search database is derived and disposable: it may be rebuilt, but it may never become the only copy of title/message text.
- Upgrade `net.zetetic:sqlcipher-android` from 4.16.0 to 4.17.0 before exposing FTS Search. SQLCipher 4.17.0 moves to the SQLite 3.53.3 baseline containing the upstream FTS5 memory-corruption fixes; 4.18.0 raises its own Android `compileSdk` to 37, so do not combine that later toolchain bump with Phase 6 without a fresh compatibility decision. The 4.17 upgrade must reopen and exercise every existing app SQLCipher database before Search work relies on it.
- Before depending on FTS in production code, add and run an arm64 instrumentation capability test against the repository's actual `net.zetetic:sqlcipher-android` build. It must create and query an FTS5 table successfully. Do not assume the host/JVM SQLite feature set proves the APK's native SQLCipher feature set.
- Implementation references: [SQLite FTS5](https://www.sqlite.org/fts5.html), [Android ICU `BreakIterator`](https://developer.android.com/reference/android/icu/text/BreakIterator), [SQLCipher for Android](https://www.zetetic.net/sqlcipher/sqlcipher-for-android/), and [SQLCipher 4.17.0 release/security notes](https://www.zetetic.net/blog/2026/07/08/sqlcipher-4.17.0-release/).

### Files/components likely involved

- `ChatActivity.kt` and `activity_chat.xml`
- New drawer layout(s), `DrawerHierarchyAdapter`, stable row models, and row view holders/layouts
- Phase 2 `ChatNavigationRepository` and Phase 3 `ChatDeletionCoordinator`
- Phase 4 `CompactActionPopup` and `ImageGalleryActivity`
- Phase 5 `NewConversationCoordinator`
- New `SearchActivity`/layout, `SearchResultAdapter`, and a shared flat chat-identity row binder
- New `preferences/chatsearch/` package containing at least `ChatSearchStore`, `ChatSearchIndexManager`, `ChatSearchIndexJournal`, `SearchTextPolicy`, `SearchableMessageProjection`, `SearchQueryCompiler`, `SearchResult`, and typed health/result models
- `ChatPreferences.kt` and every authoritative history mutation path; `ChatDeletionCoordinator`/journal; `ChatRestoreManager` and import/restore completion hooks
- `DatabaseKeys.kt` for an independent Search database key and the existing SQLCipher/database health utilities where applicable
- `app/build.gradle` for the narrowly scoped SQLCipher 4.17.0 dependency update (no incidental Android toolchain/`compileSdk` change)
- `ChatAdapter.kt`/message creation paths for future immutable message IDs and verified search-target navigation
- A unique background worker or equivalent process-resilient single-flight rebuild coordinator
- `ChatSettingsActivity.kt` / `activity_chat_settings.xml` for the companion-image toggle
- Shared folder name-entry dialog layout/controller, folder chooser, Search checkbox/result/status styles, strings, icons, and theme attributes
- `AndroidManifest.xml`, `ui-style-guide.md`, and `ui-style-guide.md` (screen coverage section)
- Focused JVM/Robolectric tests plus arm64 SQLCipher/FTS instrumentation tests

### Implementation instructions

#### Drawer and folder surface

1. Wrap/host `activity_chat.xml` in a full-screen `DrawerLayout` or equivalent overlay whose drawer child explicitly measures to 100% of available width. Disable edge-drag/open gestures with the drawer lock/gesture API while retaining programmatic animation. Change the existing top double-left-chevron from `finishActivity()` to open; add the specified right double-chevron to close. System Back closes the drawer before other navigation. Do not recreate `ChatActivity`, reparent the composer, or add competing IME/inset listeners.
2. Implement the three fixed/scroll/fixed zones and exact hierarchy from `drawer-design-spec.md` Section 2. The middle is one virtualized RecyclerView. Use shared theme/inset roles and verify status/navigation bars without accepting the framework's default partial-width drawer margin.
3. Build one typed hierarchy projection and stable-ID adapter for Image Gallery, Folders, folder rows, pinned section/rows, folder child rows, and unfiled rows. Use DiffUtil or equivalent. Every bind must reset indentation, companion image, bookmark/overlay, selection/current marker, metadata visibility, chevrons, icon/tint, enabled state, and listeners.
4. Implement Folders and per-folder accordion persistence, pinned-first alphabetical folder ordering, empty folders, subtle one-level indentation, and independent chat/folder pinning from the Phase 2 repository. Pinning an assigned chat removes only its duplicate visual occurrence; it retains folder ID.
5. Reuse Phase 4's `CompactActionPopup` for the top-level Folders menu, folder menu, and saved-chat menu. Add one shared name-entry dialog/controller for Add/Rename Folder, backed by `FolderNamePolicy`, and document it in the shared style files. Read exact titles, field labels, actions, menu order, and validation behavior from the specification.
6. Implement Move to Folder with No Folder and the same folder ordering as the hierarchy. Choose popup versus shared scrollable selector based on current list size/available space, without clipping. Mutation is metadata-only and refreshes by stable ID.
7. Implement empty and nonempty folder deletion through Phase 3. The nonempty path presents the folder warning first, then one aggregate image decision if required; neither step writes early. Pass the stable folder target to the coordinator so it re-reads membership and performs the atomic folder/chat-list commit. Never loop per-chat dialogs.
8. Add a reusable flat chat-identity binder for drawer rows and the identity portion of Search results. Do not reuse the old `ChatListAdapter` card/preview layout. Preserve model-name and memory-status preferences; memory work remains asynchronous, off-main, enabled-only, and keyed to stable chat ID. Add the exact companion-image toggle in Chat Settings with default Off; when Off, inflate/reserve no image column. Reuse current `ProfileImageResolver`/binder behavior only for bound/visible rows.

#### Search UX and matching contract

9. Implement a full-screen `SearchActivity` exactly as `drawer-design-spec.md` Section 5 now specifies: shared header titled Search with no visual header buttons; the existing theme-ready search-box assets; field focused and keyboard shown on entry; live search without a required submit; and plain Whole Words / Match Case checkbox rows directly below the field. Both options start Off for each newly opened screen, survive recreation with the query, and are not persisted as global defaults. Do not insert an options/confirmation screen.
10. Use one lifecycle-aware cancellable query pipeline off the main thread. Debounce typing with one documented constant, cancel/supersede older generations, and deliver results only when the query text, option state, and activity generation still match. Empty or punctuation-only tokenization clears results without opening histories. Search/Enter may hide the keyboard but cannot be the only trigger.
11. Implement one pure `SearchTextPolicy` as the final authority for both matching and highlight ranges:
    - segment query and document text with Android ICU `BreakIterator.getWordInstance` for the active locale;
    - normalize tokens to NFC; preserve diacritics;
    - use ICU case folding only when Match Case is Off;
    - default comparison is document-token `startsWith(queryToken)`;
    - Whole Words changes it to token equality;
    - all query tokens must match within the same title or same message, in any order.
    This must enforce the complete `search` truth table in the specification, particularly that default Search matches `Search`/`searching` but not `research`. Store a match-policy version and locale tag so a policy/locale change requests a rebuild.
12. Compile FTS `MATCH` expressions only from tokens emitted by `SearchTextPolicy`. Quote/escape every token as data, add `*` only for the approved prefix mode, and join multiple tokens with explicit AND. Never pass the raw field value through as FTS operators. Boolean, regex, user wildcards, and phrase syntax are non-goals. The exact ICU verifier must run over original text after FTS candidate retrieval because FTS candidate folding cannot by itself enforce Match Case or return authoritative highlight ranges.
13. Render one result for a title hit and one result for each matching message hit. A message result contains the shared chat identity, a short plain-text matching-context snippet with `Spannable`/equivalent highlights from verified ranges, and the real stored message date when present. Collapse display whitespace without changing the indexed original, do not interpret result text as HTML, and do not substitute the old unrelated first-message preview. Multiple hits in one chat remain reachable.

#### Encrypted FTS storage and query execution

14. Add a narrow `ChatSearchStore` backed by a separate `chat_search.db` SQLCipher database and independent `DatabaseKeys.KEY_CHAT_SEARCH` key. Reuse the repository's `net.zetetic.database.sqlcipher.SQLiteOpenHelper` pattern; do not add Room, a plaintext sidecar, or a network search service. At minimum create:
    - `search_documents` with `row_id`, build `generation`, stable `chat_id`, unique per-generation `document_key`, `document_kind` (`title`/`message`), nullable stable `message_id`, nullable legacy ordinal/time/role, original `raw_text`, ICU-derived case-folded `index_text`, content fingerprint, source revision, and chat/message ordering timestamps;
    - an external-content `search_documents_fts` table over `index_text` using FTS5 `unicode61 remove_diacritics 0` with `prefix='2 3 4'`; single-character and longer prefixes still query the normal term index and must remain supported/tested;
    - insert/update/delete triggers that keep the external-content index synchronized, following the official FTS5 ordering rules;
    - `search_meta` for schema, match-policy/tokenizer version, locale, active/build generation, corpus state, and rebuild progress;
    - ordinary indexes/uniqueness on generation + chat/document identity.
    Keep ranking column-size data enabled. Never use the trigram tokenizer: arbitrary inside-word substring behavior was explicitly rejected.
15. First update only `sqlcipher-android` to 4.17.0 and run existing arm64 create/reopen/migration/wrong-key/recovery tests for `companion_memory.db`, `lorebook.db`, `generated_images.db`, and every other SQLCipher store before creating Search data. Then assert FTS5 availability by actually creating/inserting/querying a throwaway encrypted FTS database, and exercise `PRAGMA integrity_check` plus the FTS5 integrity/rebuild command. If the shipped native library lacks FTS5, stop and surface the dependency blocker; do not silently fall back to 4.16.0 or parse all histories on each keystroke.
16. Query only the active complete/degraded generation. Fetch bounded candidate pages, apply `SearchTextPolicy` to original text, and continue fetching candidates until the requested verified-result page is full or candidates are exhausted; Match Case filtering must not cause false “end of results.” RecyclerView scrolling automatically requests subsequent pages—no visible Load More and no permanent first-page truncation.
17. Rank deterministically in the approved order: exact full-title; other exact title-token; title-prefix; exact-token message; message-prefix. Within a class use FTS5 `bm25`/term coverage, then stored message/chat recency, then stable row identity. Do not rank purely by recency. Put scoring in a pure policy test rather than scattering numeric weights through `SearchActivity`.
18. Before displaying any candidate, intersect its chat ID with a fresh authoritative `ChatNavigationSnapshot.allChats`, reject dirty/source-revision-mismatched documents, and use the current navigation title/metadata for display. This prevents a failed cleanup from exposing a deleted chat or stale title. Never treat a failed navigation read as an empty corpus.

#### Searchable projection, identity, and exact-message navigation

19. Add one `SearchableMessageProjection` used by bootstrap and incremental indexing. Index only persisted user-visible `message["message"]` content for user/assistant rows. Exclude transient image confirmation/progress rows, streaming assistant fragments until they reach a terminal state, hidden Includes/attachment bodies, internal `~file:` directives and file paths, generated-image bytes, error/provider diagnostics, reasoning/model metadata, system/settings prompts not displayed as messages, and every other auxiliary map field. Do not call model-facing projection helpers that expand hidden attachment content.
20. Give every newly created persisted message an immutable UUID field (for example `message_id`) at the common message-creation boundary, including first pending turns and detached completion paths. Message edits change text, not this ID; use the composite chat ID + message ID in the Search index so copied/imported chats cannot collide across chats. Validate duplicate/malformed imported IDs and fall back safely rather than re-keying an existing result.
21. Do not eagerly rewrite the owner's approximately 150 legacy chat histories merely to add message IDs. During the normal first rebuild, derive an index-only legacy locator from chat ID + ordinal + role + stored timestamp when present + content fingerprint. On tap, `ChatActivity` first resolves a stable message ID; otherwise it verifies the legacy ordinal/fingerprint and may scan for the same fingerprint if positions shifted. If no unique authoritative target remains, open the chat normally. Never scroll to an unverified ordinal. A future temporary owner-only ID backfill may be written separately, but it is not permanent Phase 6 runtime machinery.
22. Add optional Search-target intent extras to the existing one-chat-per-`ChatActivity` launch contract. Resolve them only after the authoritative history has loaded, then position the transcript at the row and apply a short theme-ready row emphasis without changing message text/Markdown, selection, read-aloud state, or composer/IME behavior. With no extras, preserve current open-at-bottom behavior exactly. A stale target follows the normal-open fallback and must not crash.

#### Synchronization, bootstrap, and recovery

23. Centralize Search synchronization behind `ChatSearchIndexManager`; do not let activities execute SQL directly. For every searchable body mutation, generate one opaque revision token, synchronously record that chat ID/token in encrypted `ChatSearchIndexJournal`, and write the same token as `search_revision` in the **same `SharedPreferences.Editor` operation as the authoritative `chat` JSON**. For a title mutation, place the corresponding title revision in the same committed chat-list row update. Only after the source operation succeeds may the manager update/delete derived rows off-main; clear only the exact journal token after the index transaction commits with that same revision. An index failure never turns a successfully saved chat into a failed chat, but Search excludes dirty/revision-mismatched documents rather than displaying stale text. Legacy histories with no revision are valid only through a completed rebuild generation; their first later content mutation creates the revision.
24. Audit and wire every searchable mutation, not only typed sends: first pending-conversation commit; imported chat creation; user message persistence; terminal assistant completion/failure/cancellation; generated-image message completion; edit; delete; regenerate/Make Current/branch truncation; title auto-name/manual rename; whole-chat/folder deletion; restore/import replacement; and any detached background history write. Refactor `ChatPreferences.editMessage`/`deleteMessage` through the guarded history-save path rather than leaving unobservable direct `SharedPreferences` writes. Add source-contract tests so new direct history writes cannot bypass the index coordinator.
25. Do not rewrite the index for every streaming token. Index a user message once its authoritative send/first commit succeeds; exclude the changing assistant streaming row; index that assistant row once it reaches a persisted terminal state. A structural mutation to legacy rows may replace that chat's entire index transactionally; new stable-ID rows should use targeted upsert/delete operations.
26. Deletion/rename rules are fail-safe:
    - title rename updates only the title document after the stable-ID rename commits;
    - message/chat deletion removes index rows after the authoritative deletion commits;
    - a failed cleanup leaves the dirty marker, and authoritative chat-list intersection suppresses the stale result;
    - cancelled deletion changes neither source nor index;
    - restore/import never trusts a bundled Search database and requests reconciliation/full rebuild after authoritative data is installed.
    The derived Search database and its key are excluded from chat/recovery backups.
27. Implement first-use legacy bootstrap and Rebuild Search Index through the same permanent, idempotent, single-flight rebuild pipeline. Do not create a separate permanent “legacy migration” subsystem. Build into a new generation while any prior active generation remains queryable; activate the new generation only after its corpus scan and validation complete, then remove old/incomplete generations. A first install with no active generation shows Preparing Search; an interrupted build resumes or restarts without exposing its partial generation. Re-run dirty journal entries that changed during the scan before declaring caught up.
28. If the chat list is unavailable, abort rebuild and keep Search unavailable rather than publishing empty. If individual histories are locked/corrupt, omit their body documents from the new generation, record the exact known-incomplete corpus state without message text, suppress any old body rows for those chats, and show the explicit incomplete state from the specification. Retry when storage recovers.
29. Keep **Rebuild Search Index** permanently reachable from Chat Settings and reuse the same action in Search's unavailable/corrupt state. It may close/delete and recreate only the derived `chat_search.db` and its derived state; it cannot edit histories, folder assignments, images, memory, settings, or message IDs. Corrupt/wrong-version derived databases are disposable after safe close; a delete/recreate failure leaves Search unavailable and is logged without raw queries or message text.
30. Never store query history, snippets, or raw queries outside the encrypted Search database/activity state; never log query text, indexed message text, or result snippets. Verify database, journal, WAL/SHM, temporary rebuild artifacts, and deletion all remain in app-private storage. Search works fully offline.

#### Integration and rollback boundary

31. Wire destinations: Image Gallery opens Phase 4; Settings opens the current Settings activity; New Chat calls Phase 5; Search opens the new screen. Selecting a drawer row or Search title result uses the existing one-chat-per-`ChatActivity` lifecycle rather than mutating the live activity in place. Re-check stop/finish conventions so navigation does not leak voice/TTS resources.
32. Refresh the drawer snapshot when it opens and when returning/resuming so auto-name, timestamps, pin/folder changes, origin labels, selection, and deletion are current. Search independently refreshes the authoritative all-chat metadata and index health; folder expansion never limits its corpus.
33. Keep `MainActivity`, `ChatsListFragment`, and bottom navigation reachable in this phase. They are the rollback path until Phase 7. The old inline title filter may remain only inside that rollback screen; it is not a reusable Search implementation or authority.

### Explicit non-goals

- No ordinary-launch cutover or deletion of legacy navigation classes/resources.
- No edge swipe, partial-width drawer, hamburger, inline drawer search, Playground drawer row, Projects, nested folders, or unrelated first-message preview snippets in drawer rows.
- No in-place live-chat switching and no folder-induced changes to memory, model/provider, Includes, image generation, Summarizer, or Compact behavior.
- No arbitrary inside-word substring/trigram behavior: `search` does not match `research`.
- No semantic/vector/AI/network search, attachment/document-body search, folder-name search, generated-image-byte/path search, regex, Boolean language, user wildcards, quoted phrases, search history, or recent-query suggestions.
- No eager permanent migration rewriting all legacy histories and no permanent owner-only backfill code. The derived rebuild indexes legacy data without modifying it.
- No indexing of per-token streaming fragments and no Search-database inclusion in backup/restore payloads.
- No redesign or weakening of the just-corrected chat keyboard/IME anchoring, TTS/readback Stop behavior, streaming lifecycle, or chat storage-health gates.
- No unrelated Settings transition/animation or AMOLED expansion.

### Acceptance criteria

- Drawer geometry, controls, fixed zones, exact hierarchy, and Back behavior match `drawer-design-spec.md` Sections 1-2; open/close preserves every listed live-chat state.
- Folder creation/rename/pin/expand/move/delete behavior, ordering, wording, and validation match Section 4, including aggregate image-safe deletion and cancellation atomicity.
- Pinned/current/folder/unfiled chat projections are complete, correctly ordered, never duplicated, and update after all relevant mutations.
- Drawer uses the approved flat no-preview row. Search reuses its identity/optional-metadata treatment but adds only the verified match snippet/date; recycling leaks no snippet, highlight, companion image, bookmark, selection, or metadata state.
- Search has no intermediate options screen, starts with both options Off, searches while typing, and passes all four `search` truth-table combinations. Default token-prefix matching never matches inside `research`.
- Search covers titles and visible persisted messages in every saved chat regardless of folder/accordion state; folders, hidden Includes/attachments, metadata, transient rows, and streaming fragments are not false targets.
- Results are deterministic and fully pageable; exact/title/exact-token matches outrank weaker prefixes, Match Case filtering cannot truncate later valid pages, and one chat may expose multiple separately navigable message hits.
- Tapping a new-ID result lands on the exact message. Legacy results verify ordinal/fingerprint; stale results safely open the chat normally and never land on unrelated text.
- `chat_search.db` is encrypted and offline, the old arbitrary-substring title filter is not reused, and ordinary queries do not parse all histories on the UI thread.
- The owner's approximately 150 legacy chats bootstrap through the rebuild path without rewriting source histories, duplicates, silent omissions, or a permanently required legacy-only migration.
- Send/terminal response/edit/delete/rename/truncate/chat deletion/import/restore all update or invalidate Search. A forced index failure leaves a visible dirty/unavailable state rather than stale/deleted text.
- Interrupted first build/rebuild keeps the prior generation active or shows Preparing Search, never partial empty truth; locked/corrupt source rows are explicitly disclosed; Rebuild Search Index cannot modify authoritative chats.
- Image Gallery, New Chat, Search, Settings, and saved chats all open their correct destinations; Playground is absent from the drawer.
- Drawer construction and ordinary Search queries do not open every full history, tokenize/summarize chats, decode full generated images, or block the UI on memory/index work. Only explicit off-main indexing scans histories.

### Tests/build checks

- Add `DrawerHierarchyProjectionTest`, `FolderInteractionPolicyTest`, `FolderDeleteFlowTest`, `FlatChatRowBindingTest`, and drawer destination/source contracts.
- Add pure tests for `SearchTextPolicy`, `SearchQueryCompiler`, `SearchRankingPolicy`, `SearchSnippetPolicy`, and `SearchableMessageProjection`. Cover the complete `search` matrix; multi-token AND; exact versus prefix rank; accents/case; apostrophes, hyphens, non-Latin text and ICU boundaries; punctuation-only input; embedded quotes/`*`/`OR`/`-` escaping; and highlight ranges.
- Add store/index tests for title and per-message documents, stable/duplicate message IDs, legacy locators, incremental upsert/delete, external-content trigger consistency, candidate pagination after case filtering, active-generation switching, dirty revision mismatch, interrupted rebuild, locale/policy-version rebuild, and known-incomplete corpus state.
- Add arm64 instrumentation tests that first prove SQLCipher 4.17.0 reopens every pre-upgrade encrypted store, then create/reopen the real Search FTS5 database, prove single-/multi-character prefix and exact query behavior, verify wrong-key/corrupt handling, run integrity/rebuild commands, and inspect raw database/WAL bytes to ensure a unique indexed sentence is not plaintext.
- Add synchronization/source-contract tests covering first commit, typed/voice/hands-free user turns, terminal success/failure/stop, generated images, edit, message deletion, regeneration/truncation, auto/manual rename, single/folder delete cancellation and commit, import, restore, and process death between source commit/index update.
- Add Search result-navigation tests for stable UUID, shifted-but-verifiable legacy target, duplicate legacy text, deleted/edited stale target, normal-open fallback, and absence of target extras preserving current chat open/IME/TTS behavior.
- Add Robolectric/activity tests for initial focus, no header buttons, checkbox defaults and recreation, live-query debounce/cancellation, keyboard Search action, empty/preparing/incomplete/error states, automatic next-page loading, snippet recycling, and the permanent rebuild action.
- Add Robolectric/activity tests for full-width measurement, disabled edge gesture, Back-first close, fixed-zone scrolling, current selection, state refresh, dialog validation, folder chooser, and adapter recycling.
- Add a lifecycle regression harness/manual checklist for streaming, TTS, mic/hands-free, draft, open IME, pending attachments, Includes, selected model/provider, and blank mode while opening/closing the drawer.
- Load-test the owner's 150-chat legacy corpus and synthetic hundreds/thousands of chats with common one-character/prefix terms, many hits in one chat, long messages, slow memory metadata, and companion images Off/On. Assert cancellability, bounded result pages, no UI-thread disk/SQL work, no all-history reads on the ordinary Search/drawer hot path, and no permanently hidden matches.
- Manual arm64 acceptance: run every matching-option matrix row; title and message hits; collapsed-folder coverage; exact-message navigation; live send then Search; edit/delete/rename; app kill during bootstrap/rebuild; Search DB corruption/rebuild; locked chat disclosure; light/dark/large text/TalkBack; and re-check keyboard anchoring plus both visible TTS Stop controls.
- Run `./gradlew --no-daemon test assembleDebug assembleDebugAndroidTest`, push the Phase 6 commit, and require a green `Android Checks` workflow before considering the phase complete.

---

## Phase 7 — Launcher/navigation cutover, recovery, and end-to-end hardening

### Goal

Activate the new navigation as the ordinary app experience, retire the old lower navigation only after reachability is proven, and close cross-feature migration/recovery/performance gaps under realistic lifecycle and legacy data conditions.

### Dependencies/prerequisites

- Phases 1-6 merged and individually green.
- Create a reachability checklist from both specifications before removing any route.
- Re-inspect onboarding, startup storage-health/reconciliation, activity task flags, and current `MainActivity` Back/task behavior on the integration commit.

### Files/components likely involved

- `MainActivity.kt`, `activity_main.xml`, `bottom_menu.xml`, and `AndroidManifest.xml`
- Phase 5 `NewConversationCoordinator` and pending-session journal
- `ChatsListFragment`, `PlaygroundFragment`, and legacy resources only where navigation wiring can now be removed safely
- Startup hooks for generated catalog backfill, chat-deletion recovery, pending-conversation recovery, folder metadata health, and Search dirty/rebuild recovery
- Cross-feature unit, Robolectric, instrumentation, source-contract, and performance tests
- `ui-style-guide.md` (screen coverage section) completion entries

### Implementation instructions

1. Turn `MainActivity` into the smallest safe startup/router layer that preserves current onboarding, permissions, storage-health, and recovery gates, then opens a Phase 5 blank conversation in Chat mode and finishes/does not display the old tab UI. Keep `MainActivity` as launcher unless a fresh inspection proves changing the exported launcher is safer; do not duplicate startup checks in `ChatActivity`.
2. Make ordinary cold/warm launch deterministic: it creates or restores the one appropriate blank provisional session, never reopens the last saved chat, never flashes the Chats tab, and never creates duplicate blank chat rows. Existing saved chats remain reachable only through the drawer/Search.
3. Remove the bottom-navigation wiring and permanent Playground/Chats destinations only after automated/manual reachability proves New Chat, saved chats, Search, Image Gallery, Settings, and blank Playground selection. Retain reusable `PlaygroundFragment`/controller code needed by Phase 5. Delete old adapters/resources only when `rg` proves they have no remaining compatibility/test caller; unreachable code cleanup must not reopen a deletion bypass.
4. Establish deterministic Back/task behavior across drawer, selection/bulk modes, viewer, Search, Settings, saved chats, and the blank startup chat. Drawer closes first. Do not accidentally reveal the retired `MainActivity` tab host beneath `ChatActivity`.
5. Run all idempotent recovery in a safe order before enabling destructive actions: storage outage reconciliation; generated catalog/open/backfill; deletion journals; pending first-commit journal; folder/navigation health; then Search dirty-journal replay or rebuild scheduling. Search remains derived and must not delay safe chat recovery or turn an unavailable history into an empty indexed chat.
6. Test and tune scale paths with realistic large datasets. Drawer reads the complete lightweight navigation index, ordinary Search queries read the complete active encrypted FTS generation, Gallery reads only its catalog, adapters decode thumbnails only, and optional memory/companion work remains cancellable/stable-ID keyed. Add instrumentation/counters or source contracts rather than relying only on visual impressions.
7. Complete accessibility, localization, theme, and state-restoration review against every numbered acceptance item in both specifications. Verify Title Caps and exact owner-approved strings directly from the spec files. Update `ui-style-guide.md` (screen coverage section) for the new shared compact popup, name-entry dialog, three-action dialog, segmented selector, drawer, Search, Gallery, and flat rows.
8. Preserve compatibility fallbacks: missing chat mode means Chat; missing folder assignment means unfiled; missing expansion/settings keys use specification defaults; legacy generated-image ownership remains conservative; last-known gallery labels survive origin deletion; old copied references never gain ownership; legacy Search hits use verified ordinal/fingerprint fallback without rewriting source histories. Do not add an eager destructive migration or delete legacy metadata merely because the new path is active.

### Explicit non-goals

- No new destinations, Projects, Companions/Characters relocation, gallery paging UI, new Playground features, or unrelated visual redesign.
- No removal of legacy data fields or compatibility readers without a separate measured deprecation plan.
- No redesign of voice, streaming, Summarizer/Compact, Includes, memory, provider, or token-accounting semantics.
- No expansion of parked AMOLED/custom-theme decisions.

### Acceptance criteria

- Ordinary launch immediately shows one blank Chat-mode conversation with the selector and no old-tab flash or last-chat reopen.
- Every approved destination remains reachable after bottom-navigation retirement; Playground exists only through the blank-mode selector.
- Back/task navigation cannot reveal or recreate the retired tab surface and still honors drawer-first close behavior.
- All legacy/default/migration cases above work without guessed ownership/folder assignment or destructive reset.
- Recovery after process death at image registration, chat/folder deletion, first-chat commit, catalog backfill, Search index synchronization, and Search rebuild generation activation is idempotent and safe.
- The full acceptance lists in `drawer-design-spec.md` Section 14 and `image-gallery-spec.md` Section 15 pass, including live-chat preservation and large-list recycling/performance.

### Tests/build checks

- Add launcher/navigation reachability and task-stack source/Robolectric tests, plus cold/warm/process-restored startup tests.
- Add an end-to-end policy matrix covering legacy chats/images, copied references, renamed/deleted origins, pinned assigned chats, folders with mixed locked/unlocked ownership, and cancellation at every dialog boundary.
- Run instrumentation on an arm64 device for SQLCipher catalog/Search migration and FTS5 behavior, encrypted metadata commits, journal/rebuild recovery, configuration/process restoration, and large RecyclerViews.
- Manually execute every numbered acceptance item from both specifications on light/dark themes and with accessibility services/large text where practical. Record failures against the specification item number, not a paraphrased checklist.
- Required final gate: `./gradlew --no-daemon test assembleDebug assembleDebugAndroidTest`, followed by a green `Android Checks` workflow on the merged integration commit.

## Final release rule

The feature is not product-complete merely because the drawer, Search screen, or gallery renders. It is complete only after Phase 7, when all specification acceptance items pass, no reachable deletion path can bypass ownership/explicit choice/Lock/storage-health/missing-image safety, and Search cannot silently expose stale, deleted, partial, or unencrypted conversation text.

---

# Phase 8+ — Stable Chat Identity, Database, Backup, and Restore Safety Review

**Review date:** August 31, 2026

**Reviewed branch:** `agent/update-drawer-plan` at `cf725716`

**Main at review time:** `0d16b3c`

**Branch relationship:** the reviewed branch is 37 commits ahead of Main and 0 commits behind. It is not equal to Main.

**Phase 7 status:** complete. Nothing below reopens or renumbers Phase 7.

## Review verdict

**Do not merge this branch to Main yet.** Ordinary upgrade behavior for legacy chats is mostly sound: an existing stored chat ID remains the identity, a row with no explicit ID still derives the historical title hash, new chats receive UUIDs, and a title rename no longer moves history/settings or changes the ID. No eager rewrite of legacy chat histories is required or approved.

The review nevertheless found three pre-Main safety blockers and one unfinished product boundary:

| Priority | Finding | Consequence if left unchanged | Required point of completion |
|---|---|---|---|
| P0 | `GeneratedImageCatalogReconciler` deletes every UUID-named image file that is absent from the active catalog, and startup runs it before backfill. A missing/recreated-empty `generated_images.db` therefore looks like an authoritative empty catalog. | Existing generated-image bytes can be permanently deleted before chats can repopulate the catalog. Gallery-only images whose origin chat was deleted cannot be repopulated at all. | Phase 8 before Main |
| P0 | A few code paths read `chat["id"]` directly instead of `ChatPreferences.storedChatId(chat)`. | A legacy row with no explicit `id` can be missed by auto-name, rename recovery, or image-reference protection. The last case can delete a still-referenced legacy image file. | Phase 8 before Main |
| P0 | SQLCipher changed from 4.16.0 to 4.17.0, but CI only compiles instrumentation tests; it does not run them on Android. | Green CI does not prove that the owner's existing encrypted databases reopen on the shipped arm64 runtime. | Phase 8 before Main |
| P1 | `ChatRestoreManager` is engine-only and has no supported UI caller. Its raw file replacement does not yet form a safe whole-app state-replacement transaction. | A future restore can mix restored chat files with cached pre-restore preferences, stale mutation journals, a stale Search index, and catalog backfill markers. | Phase 9 before any restore UI/caller is enabled |

The retired database-health build plan predated stable UUIDs,
`generated_images.db`, and `chat_search.db` and is not an active authority.
Its still-relevant supersession facts are captured here: `ChatRestoreManager`
remains engine-only, portable chat restore remains unimplemented, neither
restore path may be enabled before Phase 9's whole-chat-set replacement
boundary, and no legacy-data migration or discard is authorized by this plan.
The old file was removed from `legacy/` so an active phase never depends on a
trash/archive document.

## Facts an implementation agent must preserve

1. `ChatPreferences.storedChatId(chat)` is the single compatibility rule:
   - use the stored `id` when the key is present;
   - for an old row with no `id`, use the existing hash-of-stored-name behavior;
   - do not change malformed/blank-ID behavior without a measured fixture and owner approval;
   - do not silently rewrite the source row merely because it was read.
2. A title is mutable display data. A chat ID is immutable storage identity. Renaming a chat must not rename/move history, settings, attachments, generated-image ownership, memory rows, or Search identity.
3. UUIDs with hyphens and historical hash IDs are both valid. Restore/import validators must accept both and reject path traversal.
4. `chat_search.db` is derived and disposable. It must never be treated as backup truth.
5. `generated_images.db` is not fully derived. Locks, tombstones, origin metadata, backfill completion, and gallery records whose origin chat was deleted cannot all be reconstructed from chat histories.
6. Human-Readable Chat Backup is preservation/export, not a full-fidelity restore artifact. It does not carry stable IDs, folder definitions, or per-chat settings.
7. Same-install chat recovery ZIPs contain encrypted `chat_list`, histories, and per-chat settings. The folder catalog and assignments travel because they are in `chat_list`.
8. Portable `chat-logical-v1` contains chat rows, histories, IDs, and per-chat settings, but not the separate folder catalog. A v1 row can therefore refer to a `folder_id` that is absent after restore.
9. No legacy-data rewrite, compatibility removal, generated-image deletion-policy change, restore merge rule, new logging, or user-facing recovery wording may be implemented without owner approval. Tests and documentation may describe the required decision.
10. The owner currently has no backups. Do not use the owner's only installed data set as the first restore/migration test.

## What the owner is likely to keep or lose if nothing else is done

| Scenario | Expected result now |
|---|---|
| Install this build over an existing installation; open and rename ordinary legacy chats | Expected to preserve messages/settings and keep their existing IDs. This is the healthy path already implemented. |
| Legacy chat-list row has no explicit `id` | Most paths still derive the old hash, but the direct-reader exceptions listed in Phase 8 can miss it. No source rewrite is recommended. |
| Create a new chat after upgrade | It receives a UUID that stays unchanged across rename. |
| Lose/recreate `chat_search.db` | Search can rebuild from authoritative chats; no chat content should be lost. |
| Restore chats without forcing Search replacement | Search can retain pre-restore rows/journal state; a legacy null-revision row can display stale pre-restore text. |
| Lose/recreate `generated_images.db` while UUID-named image files remain | Current startup reconciliation can delete those files. Locks, tombstones, and gallery-only records are also lost. |
| Use a same-install chat recovery ZIP | The engine exists, but there is no supported UI and the state-replacement hazards in Phase 9 remain. |
| Use a portable recovery package on a fresh install | The package carries logical chats, but chat import/restore is not implemented. Folder definitions are missing from `chat-logical-v1`. |
| Use Human-Readable Chat Backup | Message text is preserved for reading; it is not sufficient to recreate exact app state. |

## Phase 8 — Pre-Main identity, catalog, and SQLCipher safety

**This entire phase is a Main-merge blocker. Do not start a legacy migration.**

### 8.0 Start gate and allowed scope

1. Re-read `CLAUDE.md`, this Phase 8 section, and the inlined supersession facts above. Do not use a `legacy/` document as active planning authority.
2. Confirm the working branch still contains Phase 7 and has not diverged from Main in storage code since this review. If it has, redo the relevant diff before editing.
3. This review authorizes documentation only. Before any Phase 8 code edit, present the exact numbered item and expected files and obtain owner approval. Do not treat publication of this plan as approval to alter legacy behavior or data.
4. After the owner approves a scoped Phase 8 implementation, stop and ask again before any additional change that would:
   - writing an explicit `id` into a legacy row that previously lacked it;
   - changing which legacy images are considered owned or deletable;
   - discarding any existing metadata/file;
   - changing logs or adding log content;
   - changing visible backup/restore wording.

### 8.1 Make stable identity use one compatibility helper

Audit all chat-list consumers. For each consumer, prove whether it needs the stable identity. Replace direct `chat["id"]` reads with `ChatPreferences.storedChatId(chat)` when it does.

Known required fixes at review time:

- `ChatPreferences.getChatName`: locate the row through `storedChatId` so auto-name can find a missing-ID legacy row.
- `GeneratedImageFiles.deleteIfUnreferenced`: scan the history of a missing-ID legacy row before deleting a candidate image file.
- `RenameJournal.reconcile`: build `liveIds` through `storedChatId` so recovery does not misclassify a live legacy chat.

Then handle the two stale hash-collision rules deliberately:

- `ChatPreferences.checkDuplicate` currently treats a legacy ID equal to `Hash.hash(newTitle)` as a duplicate even when no chat currently has that title. With immutable IDs this can permanently reserve a former title. The recommended rule is title equality only, excluding the chat being renamed. Write a regression test first; ask the owner if any behavior ambiguity remains.
- `getAvailableChatIdForAutoname` has the same historical ID-vs-title coupling. Availability should be based on current title, not an immutable old ID. Preserve the visible auto-name numbering contract with tests.

`ChatPreferences.addChat` still creates a hash-derived ID and has no production caller. Do not leave a callable second creation contract. After `rg` and source-contract tests prove it is unused, either remove it or make it delegate to the UUID coordinator. Do not guess which option is source-compatible; choose the smallest proven change.

Required tests:

- a no-explicit-ID row can be opened, auto-named, renamed, and found after restart without writing a new ID;
- renaming `Old` to `New` does not prevent a separate new chat from taking title `Old`;
- two new chats never share a UUID and rename does not change either UUID;
- image reference scanning includes missing-ID rows and cannot delete their referenced bytes;
- rename-journal reconciliation treats a missing-ID row as live;
- a source-contract test fails if a new chat-list identity reader bypasses `storedChatId` without an explicit documented reason;
- a source-contract test fails if production calls the old hash-ID `addChat` path.

### 8.2 Stop unproven generated-image deletion

Files:

- `preferences/generatedimages/GeneratedImageCatalogBackfill.kt`
- `preferences/generatedimages/GeneratedImageCatalogStore.kt`
- `imagegen/GeneratedImageFiles.kt`
- the image-registration journal/atomic writer used by new image generation
- `app/MainApplication.kt`

Required behavior:

1. An empty/new/recreated catalog is not proof that every UUID-named image is orphaned.
2. Never delete a completed image merely because its catalog row is absent.
3. Only delete a temporary file or interrupted registration when a durable transaction record proves that exact file was never committed. Filename shape alone is not proof.
4. Backfill authoritative chats before any conservative orphan classification. Reordering alone is insufficient because gallery-only images may no longer have an origin chat.
5. If catalog authority is uncertain, preserve bytes and report/hold an unavailable or needs-recovery state. Do not convert uncertainty into an empty gallery and do not silently create a new authoritative empty database over a missing old one.
6. Use `SearchableMessageProjection.MESSAGE_ID_KEY`/`message_id` for a backfilled generated image's origin message ID. Do not read `message["id"]`, which is a different/nonexistent field for new persisted messages.
7. Preserve locks, tombstones, last-known origin labels, and copied-reference ownership rules. This phase does not invent lost metadata.

Required failure-injection tests:

- catalog DB absent + UUID files + authoritative chat references: no file deleted; rows can be backfilled;
- catalog DB absent + gallery-only UUID file: no file deleted;
- empty catalog DB + UUID files: no file deleted;
- locked/wrong-key/corrupt catalog: no image or metadata deletion;
- interrupted `.catalogtmp`: only the proven temporary file is eligible for cleanup;
- committed catalog row + missing file: existing tombstone behavior remains conservative;
- process death before/after file rename and before/after catalog commit is idempotent;
- backfill writes the real `message_id` when present.

### 8.3 Prove SQLCipher 4.17.0 against pre-upgrade stores

The green `Android Checks` run for `cf725716` ran unit tests, built the debug APK, and compiled instrumentation tests. It did **not** run `connectedAndroidTest`. Do not mark this item complete from CI alone.

On a real or virtual **arm64** Android runtime using the same native packaging as release:

1. With a build pinned to SQLCipher 4.16.0, create non-empty fixtures for:
   - `companion_memory.db`;
   - `lorebook.db`;
   - `generated_images.db` where applicable;
   - any other pre-existing SQLCipher store.
2. Preserve the database files and their real app-managed keys in the same test installation. Do not export plaintext and call that an upgrade test.
3. Install/upgrade to the 4.17.0 build without clearing app data.
4. For each database, open it, query known rows, run `PRAGMA integrity_check`, close it, restart the process, and reopen it.
5. Test wrong-key and corrupt-file handling without overwriting the original fixture.
6. Separately prove encrypted FTS5 create/insert/query/reopen/integrity for `chat_search.db`.
7. Confirm no unique fixture sentence appears as plaintext in the DB, WAL, SHM, or temporary files.
8. Record device ABI, Android version, old/new app commits, row counts, and pass/fail. Do not record message contents or keys.

### 8.4 Phase 8 exit gate

Phase 8 is complete only when all of the following are true:

- the three known direct-ID compatibility bugs are fixed and repository-wide audit results are recorded in the commit/PR;
- the generated-image DB-loss tests prove UUID image bytes are preserved;
- the real `message_id` is used for catalog origins;
- 4.16.0-to-4.17.0 arm64 reopen tests pass for every existing encrypted database;
- `./gradlew --no-daemon test assembleDebug assembleDebugAndroidTest` passes;
- GitHub `Android Checks` is green on the exact candidate commit;
- no legacy row/history was rewritten and no owner data was used as the only test copy.

#### 8.4 status of record

Audited against branch `agent/phase-8-pre-main-safety` on September 3, 2026.
Each line reports the state of the gate requirement itself, not the state of
the work behind it.

| Gate requirement | Status |
|---|---|
| The three known direct-ID compatibility bugs are fixed and the repository-wide audit is recorded | **Met.** `ChatPreferences.getChatName`, `GeneratedImageFiles.deleteIfUnreferenced` and `RenameJournal.reconcile` all resolve identity through `storedChatId`. The full audit of every chat-list consumer is recorded in `phase-8-regression-audit.md` and enforced by `ChatIdentityCompatibilityTest`. |
| The generated-image DB-loss tests prove UUID image bytes are preserved | **Written, never executed.** Every one of these cases needs a real SQLCipher catalog, so they live in `app/src/androidTest` and CI only compiles them. |
| The real `message_id` is used for catalog origins | **Met.** `GeneratedImageCatalogBackfill` reads `SearchableMessageProjection.MESSAGE_ID_KEY`, enforced by a unit test that runs in CI. |
| 4.16.0-to-4.17.0 arm64 reopen tests pass for every existing encrypted database | **Not executed.** No arm64 Android runtime has been available to this work. See "Why 8.3 is still unproven" below. |
| `./gradlew --no-daemon test assembleDebug assembleDebugAndroidTest` passes | **Met, in GitHub Actions.** `Android Checks` runs exactly those tasks, plus the Beta identity assertion. It has not been run inside a work-mode session, which has no Android SDK. |
| GitHub `Android Checks` is green on the exact candidate commit | **Met** on the Phase 8 repair candidate `1032d69a`. Later commits on the branch belong to the 8.6 conversion lane, which is not part of this gate. |
| No legacy row/history was rewritten and no owner data was used as the only test copy | **Met.** `editChat` never writes an `id` into a row that lacked one, which a source contract enforces; every fixture in the suite is synthetic. |

**Phase 8.4 is therefore not complete.** Two requirements — the generated-image
DB-loss proofs and the SQLCipher upgrade proof — are written and compiling but
have never run, because both need an arm64 Android runtime.

#### The complete inventory of SQLCipher stores

8.3 asks for "any other pre-existing SQLCipher store". There are exactly four
encrypted databases with app-managed keys, and no others:

| Database | Key | Pre-existing at 4.16.0 |
|---|---|---|
| `companion_memory.db` | `DatabaseKeys.KEY_MEMORY` | yes — fixture |
| `lorebook.db` | `DatabaseKeys.KEY_LOREBOOK` | yes — fixture |
| `generated_images.db` | `DatabaseKeys.KEY_GENERATED_IMAGES` | yes — fixture |
| `chat_search.db` | `DatabaseKeys.KEY_CHAT_SEARCH` | no — introduced after the pinned 4.16.0 commit, so it is only ever created by 4.17.0 and is covered by 8.3's separate encrypted-FTS5 requirement |

`profile_images.db` is deliberately plain SQLite and is not in scope for 8.3.

#### Why 8.3 is still unproven

The harness exists and is complete: `.github/workflows/sqlcipher-arm64-upgrade.yml`
builds a fixture producer from the pinned 4.16.0 commit `94d58f62`, creates the
three encrypted fixtures with the app's own keys, upgrades in place without
clearing data, then reopens, queries, integrity-checks, restarts the process and
reopens again, exercises wrong-key and corrupt handling on copies, proves
encrypted FTS5, and checks that no fixture sentence appears in any database,
WAL, SHM or journal file. `SqlCipherPreUpgradeFixtureInstrumentedTest` and
`SqlCipherPostUpgradeInstrumentedTest` carry that work and compile in CI.

What is missing is only the machine. The app ships `arm64-v8a` native code
only, so it cannot run on the ordinary x86_64 CI runner or on a work-mode
container. The workflow targets a self-hosted arm64 Android runner with an
attached device; no such runner is registered for this repository, and the
workflow file has never existed on the default branch, so it cannot even be
started from the Actions tab.

Choosing where to run it is an owner decision, because each option has a
different cost and a different trust boundary. It must never be run against a
device holding the owner's data; the workflow already refuses to start without
an explicit disposable-device confirmation.

### 8.5 Separate-install Beta lane before owner testing

**Owner requirement, August 31, 2026:** if the owner is asked to inspect or test any of this work before the future phases are complete, provide a **Beta** that installs beside the working pre-release. Never provide an APK that updates/replaces `com.soulphosphor.phosphorshines`.

Current risk: `app/build.gradle` gives debug/release the same application ID, `com.soulphosphor.phosphorshines`, and `.github/workflows/release.yml` explicitly says its debug-signed test prerelease installs over prior debug builds. That existing artifact is not an acceptable owner-test vehicle.

Before requesting owner testing:

1. Add a dedicated Beta variant, preferably a `beta` build type derived from the current minified debug/test configuration, with an explicit `applicationIdSuffix ".beta"`. The resolved package must be `com.soulphosphor.phosphorshines.beta` or another owner-approved distinct ID.
2. Give it an unmistakable app label such as `Phosphor Shines Beta` and a visible Beta version suffix. Do not rely on the icon alone.
3. Keep `${applicationId}.fileprovider` and audit every provider authority, intent package, deep-link scheme, `PendingIntent`, WorkManager name, and exported component for package-safe placeholders. Remove/fix any hard-coded production package collision before distribution.
4. Use a separate Beta workflow/release/tag and filename, for example `phosphor-shines-beta.apk`. It must not delete, replace, or retag the existing `latest` release and must not publish the production-ID APK under a Beta name.
5. Add a workflow assertion that inspects the built APK and fails unless its manifest application ID is the Beta ID. Filename/title checks are not enough.
6. On an Android test device, install the working pre-release first and the Beta second. Prove both package IDs remain installed, both launch independently, and uninstalling Beta leaves the pre-release and its data intact.
7. Keep Beta app-private files, external app-specific files, notification channels, scheduled work, and preferences isolated by package. If the user selects a shared backup folder manually, Beta artifact names must not overwrite working-copy artifacts.
8. Publish Beta installation/removal instructions that name the Beta label/package. Never instruct the owner to uninstall the working pre-release.

Important limit: a side-by-side Beta has a different Android sandbox/UID and Keystore scope. It will **not** automatically see the working pre-release's private chats, encrypted preferences, or database keys. Beta can test clean-install behavior, UI, new-chat UUIDs, synthetic legacy fixtures, and backup/restore on Beta-owned data. It cannot by itself prove an in-place upgrade of the owner's working corpus. Do not solve that by copying private data or creating a hidden migration/import path without separate owner approval.

Required Beta tests:

- Gradle/task test proves the Beta manifest package and visible label differ from production;
- source-contract test rejects a Beta artifact with the production application ID;
- provider-authority uniqueness test;
- side-by-side install/launch/uninstall smoke test on Android;
- Beta release workflow leaves the `latest` working pre-release release/tag untouched.

If no owner testing is requested before completion, this lane may be built immediately before the first requested owner test. Once the owner test is requested, it is a hard gate.

## Phase 8.6 — Temporary owner-only legacy conversion lane

**Owner decision, September 3, 2026:** the owner is the only legacy user expected to require this migration. Prefer a disposable one-time converter over prematurely shipping a generalized permanent restore/import feature. This lane exists only to move the owner's pre-Phase-8 corpus into the post-Phase-8 data model, can be implemented as a temporary debug utility, plugin, script, or other isolated harness, and may be removed after migration and verification. It does not replace the permanent Phase 9-11 architecture.

**Start gate (amended by owner decision, September 3, 2026):** this lane no longer waits for Phase 8.4. The owner has directed that the owner-only conversion must not be blocked on hardware, a local emulator, or a phone-to-computer connection. The Phase 8.4 arm64 and general SQLCipher compatibility proof remains **unresolved and recorded as unresolved**; it is simply no longer a precondition for this lane.

The safety the gate existed to provide is supplied instead by the shape of the operation: the working pre-release stays installed and untouched, the original exports are preserved and never opened for writing, the converter runs only on a disposable copy, and the destination is a Beta that can be wiped. A failed conversion is a failed attempt, not a loss.

This lane is transitional and is not an additional condition for declaring Phase 8 itself complete.

### 8.6.1 Audit the actual legacy backup before choosing converter architecture

1. Inspect the exact backup/export formats the owner's current working version can produce, including the same-install Recovery Backup, Human-Readable Chat Backup, and portable logical package if present.
2. Inventory what each artifact actually carries: chat list, histories, stored IDs and missing-explicit-ID rows, per-chat settings, folder catalog and assignments, pins/timestamps/modes, attachments/Includes, Companion/Profile references, memory/lorebook data, generated-image metadata/bytes, and any other state required to reproduce the owner's current corpus.
3. Determine which artifacts are self-contained and which depend on installation-specific encrypted preferences, SQLCipher keys, Android Keystore scope, package identity, or app-private files. Do not assume a backup that can be created can also be opened by the side-by-side Beta.
4. Record every gap between the legacy artifact and the current destination model before writing conversion code. The permanent Phase 9, 10, and 11 components are known to be incomplete and are not assumed to exist for this lane.
5. Choose the smallest converter architecture only after that audit. If the current working build cannot produce sufficiently recoverable input, propose the smallest temporary exporter change needed and obtain owner approval before implementing it.

### 8.6.2 Protect the working installation and source backup

1. Never uninstall, clear, overwrite, or update the working pre-release as the first migration test.
2. Create and verify the legacy backup while the working app is still functional. Keep the original artifact untouched and perform conversion only on a duplicate.
3. Keep at least one verified copy outside app-private storage and preferably outside the phone before using owner data in the migration rehearsal.
4. The converter must never modify the source archive in place. A failed attempt is discarded; the source artifact remains reusable for the next attempt.
5. All first imports/conversions run against the separate Beta package or another disposable isolated target. They must not share the working package's private storage or overwrite its backup artifacts.

### 8.6.3 One-time converter behavior

1. The converter may intentionally support only the owner's actual legacy application version(s) and backup shape. It is not required to become a generalized historical importer or permanent product feature.
2. Build an explicit old-to-new mapping for every preserved data category found in 8.6.1 rather than treating “restore chats” as one opaque operation.
3. Preserve existing chat identity. Historical hash IDs remain valid; a row with no explicit `id` follows `ChatPreferences.storedChatId(chat)` compatibility behavior; titles never become a reason to re-key a chat during conversion.
4. Produce either a new converted artifact or a fresh Beta-owned destination data set, depending on the encryption/key findings from 8.6.1. A temporary Android debug utility, desktop/scripted converter, or other narrow harness is acceptable if it keeps the source isolated and the result verifiable.
5. Fail closed on an unknown schema/version, missing required file, malformed/duplicate identity, hash mismatch, unreadable encrypted input, or other required field the converter cannot safely map. Do not silently skip data and call the conversion successful.
6. `chat_search.db` remains derived and is never migration truth. Rebuild Search from the converted authoritative chats after the destination opens successfully.
7. Generated-image data is converted only to the extent the legacy source actually contains recoverable catalog metadata and bytes. If a source artifact cannot preserve some image state, disclose that gap before using it; never fabricate ownership, locks, tombstones, or missing bytes.
8. Produce a migration report containing structural counts, IDs/fingerprints, included data categories, warnings, and pass/fail results. Do not put message text, credentials, database keys, or other private payloads in the report/logs.

### 8.6.4 Relationship to the permanent Phase 9 restore boundary

1. This temporary lane does **not** authorize a reachable UI/activity/debug caller of `ChatRestoreManager.restoreFromArchive`.
2. Prefer a converter that constructs a fresh disposable Beta-owned destination or converted package without replacing a live authoritative chat set. That keeps conversion failure disposable rather than requiring the production crash-safe replacement transaction immediately.
3. If the chosen converter would replace an already-live authoritative chat set, reuse/call `ChatRestoreManager.restoreFromArchive`, or otherwise expose the same mixed-state hazards Phase 9 exists to solve, stop and complete the applicable Phase 9 replacement boundary first. Do not create a second unsafe restore engine merely because the tool is temporary.
4. This lane adds no permanent restore/import UI and does not settle the future Phase 10 generated-image backup policy or Phase 11 replace-versus-merge semantics.

### 8.6.5 Conversion rehearsal and exit

1. **Amended by owner decision, September 3, 2026.** Do not build synthetic legacy-format fixtures for this converter. The owner's real exported corpus is the test corpus from the first attempt onward. The earlier synthetic-first rule is superseded, not merely relaxed.

   The reasoning the owner gave, recorded so a later reader does not "restore" the old rule: neither the authoritative source installation nor the original exports are at risk, so a failed attempt costs a Beta reset and another copy of the export — not data. Synthetic fixtures would only delay the one test that actually matters.

   The converter must in exchange:
   - never modify the original export, and treat its input as read-only;
   - seed only a fresh, empty Beta, and refuse a destination that already holds chats;
   - fail visibly rather than silently omit anything;
   - emit structural reporting sufficient to say what migrated and what did not.

   Ordinary JVM unit tests of the converter's parsing, validation and planning logic are not "synthetic fixtures" in the sense being retired here, and are still expected.
2. Copy the verified original export and convert the copy into the separate Beta/disposable target. The original is never the converter's input.
3. Restart the target and compare at minimum: chat count and stable IDs; per-chat message counts/fingerprints; names, pins, timestamps, modes, folder catalog/assignments, and settings-key counts; plus memory/lorebook/profile/generated-image state to the extent those categories are included by the selected legacy artifact.
4. Any unexplained mismatch is a failed conversion. Reset/discard the Beta target, correct the converter, and run again from a fresh copy of the original backup.
5. After automated comparison passes, the owner spot-checks representative legacy chats and any high-value state that is meaningful only visually or behaviorally.
6. Only after the disposable migration survives restart and comparison should an in-place upgrade of the working package be considered.
7. Keep the untouched original backup and at least one additional verified copy through the real upgrade and post-upgrade verification period.
8. After the owner's corpus has migrated successfully, the converter may be removed from the product code. Retain only reusable non-owner-specific tests or format notes if they continue to provide value.
9. Phase 9-11 remain the authority for any permanent general-purpose backup restore/import capability implemented later.

## Phase 9 — Safe whole-chat-set replacement and restore engine

**Required before any UI, activity, debug action, or import path can call `ChatRestoreManager.restoreFromArchive`.** If this phase is deferred beyond the Main merge, keep restore engine-only and add a test proving there is no reachable caller.

### 9.1 Define one replacement boundary

Implement one coordinator for “the authoritative chat set was replaced.” `ChatRestoreManager` must call it; future portable replace/import must reuse it. Do not scatter cleanup calls through an Activity.

The coordinator must own this order:

1. Block new chat reads/writes and wait for current chat mutations to settle.
2. Refuse to start while any incompatible journal is pending: rename, chat deletion, pending first-conversation commit, startup provisional session, or Search update. Either settle it before staging or stop with a typed reason. Do not silently clear an unexamined journal.
3. Validate archive and stage every byte.
4. Durably commit the STAGED journal. If `commit()` fails, stop before quarantine/swap.
5. Copy every current chat file to quarantine and verify every quarantine hash before replacing anything.
6. Durably commit the SWAPPING journal. If `commit()` fails, stop before swap.
7. Replace the complete file set.
8. Verify the live file set exactly matches the manifest: required files present, hashes equal, and unlisted chat-storage files absent.
9. Mark source replacement committed with a new opaque source generation.
10. Invalidate all cached `SecurePrefs` handles for replaced names before any read. A controlled process restart is still required; cache invalidation is defense in depth, not permission to continue normal UI work.
11. Invalidate/rebase every dependent store as described in 9.3.
12. Clear the restore journal only after the live set and dependent invalidation markers are durable.
13. Enter a restart-only state and perform the controlled restart. No chat UI or startup maintenance may run against mixed old/new state.

### 9.2 Harden archive and crash validation

In `ChatRestoreManager`:

- require the supported `manifest_version` and reject unknown versions;
- require exactly one `enc.chat_list.xml`;
- cross-check the manifest chat array against the exact `enc.chat_<id>.xml` and `enc.settings.<id>.xml` set;
- require unique IDs and safe filenames; accept historical hash IDs and UUIDs;
- store expected hashes in the restore journal, not only filenames;
- on startup, revalidate staged hashes and the manifest before resuming;
- make journal writes return success/failure and never swallow a failed commit;
- treat delete/copy failures as failures; verify the final active set;
- do not clear an `UNRECOVERABLE` journal and continue launch on a possibly mixed chat set. Keep a fail-closed recovery state that offers only verified retry/quarantine choices after owner-approved wording exists;
- retain and verify pre-restore quarantine files. Never overwrite a previous quarantine snapshot.

### 9.3 Rebase dependent state after a committed replacement

Search:

- add an explicit `onAuthoritativeChatSetReplaced(sourceGeneration)` path;
- close and discard/recreate `chat_search.db` only after safe source replacement;
- clear/rebase `chat_search_journal` and force a full generation rebuild;
- block query results until the rebuild is sourced from the new generation;
- add a regression for legacy rows with null source revisions so stale indexed text can never appear after restore.

Generated-image catalog:

- do not discard `generated_images.db`; it contains non-derived locks/tombstones/gallery state;
- synchronize origin names against the restored chat list;
- clear/requeue backfill-completion markers for restored chat IDs so older restored histories are scanned;
- preserve active rows, tombstones, locks, last-known labels, and gallery-only rows;
- run this synchronization after restore commit, never before a pending restore resumes.

Startup:

- move `ChatRestoreManager.resumeIfPending` before generated-catalog maintenance and before any component can open/cache chat preferences;
- if recovery cannot settle safely, stop chat-dependent startup rather than continuing through outage, deletion, rename, pending-conversation, navigation, catalog, or Search maintenance;
- ensure no stale `chat_deletion_journal` can immediately re-delete a chat restored from an older snapshot.

### 9.4 Required restore tests

- restore a set containing only historical hash IDs;
- restore a mixed set of historical hashes and UUIDs;
- restore renamed chats and prove IDs, history/settings filenames, attachments, memory references, folder assignments, and generated-image origins stay coherent;
- process death after each numbered step in 9.1, including failed journal commits, failed quarantine copy, failed deletion, partial live copy, and restart before derived rebuild;
- stale deletion, rename, pending-conversation, startup-session, and Search journals each block or settle predictably;
- cached `SecurePrefs` handles cannot write pre-restore state after swap;
- old Search results never appear after restore, including null-revision legacy results;
- catalog backfill markers do not suppress restored older histories;
- malformed manifest version, missing chat list, extra file, missing settings/history, duplicate ID, unsafe filename, and hash mismatch all fail before mutation;
- a failed restore leaves either the complete old set or the complete verified new set, never a mixed visible set.

### 9.5 Phase 9 exit gate

- Unit and instrumentation tests pass for the complete crash matrix.
- A source-contract test proves the engine has no reachable caller until the approved UI is implemented.
- A disposable installation completes backup → mutate → restore → restart → compare, with exact chat IDs, row counts, folder catalog, settings keys, and message fingerprints matching the snapshot.
- The owner approves the recovery wording before UI is added. Do not infer approval from approval of this technical plan.

#### 9.5 status of record

Audited against branch `agent/phase-8-pre-main-safety` (continued on
`claude/phase-8-safety-continuation-a36jxx`, then
`claude/phase-9-replacement-coordinator-ebnptm`) on September 5, 2026. Each line
reports the state of the exit-gate requirement itself.

| Exit-gate requirement | Status |
|---|---|
| Unit and instrumentation tests pass for the complete crash matrix | **Substantially done, engine-only; the full process-death matrix is not.** The 9.2 archive/manifest validation is done and unit-tested: `ChatRestoreManager` requires the supported `manifest_version` and cross-checks the manifest `chats` array against the exact archive entries before any file is read, via the pure `ChatRestorePlanner.manifestDefect` (`ChatRestorePlannerTest`). The cross-check matches what `RecoveryBackupManager` produces: the chat list is required; each declared chat's history and settings files are optional; the rejections are an unsupported version, a missing chat list, a per-chat file for an undeclared chat, and a duplicate or unsafe id. The 9.2 journal-integrity items are Robolectric-tested: `writeJournal` returns the real commit result and a commit that does not land stops the restore before quarantine/swap; the journal stores each staged file's SHA-256; and startup re-verifies the staged bytes by hash before finishing a swap (`ChatRestoreJournalRecoveryTest`). The remaining 9.2 hardening is now done and tested: `performSwap` treats a delete or copy that does not take as a failure, and after the swap the engine verifies the live chat-storage set exactly matches the manifest hashes — every declared file present with its hash, no unlisted file — via the pure `ChatRestorePlanner.liveSetDefect`, before it clears the journal (`ChatRestorePlannerTest`, and an end-to-end `ChatRestoreEngineTest` that restores a real archive, replaces the complete set, deletes a superseded file, and rejects a hash-mismatched archive before any mutation). The 9.1 replacement coordinator is built (`ChatSetReplacementCoordinator`): `ChatRestoreManager` routes through it; before staging it settles the recoverable pending operations by running their existing reconcilers, then refuses with a typed reason if a rename, deletion, first-conversation commit, or provisional session is still pending or unreadable — never silently clearing a journal (pure `blockingReason` unit tests; a Robolectric settle-or-refuse test). The 9.3 dependent-store rebase is built and, after a verified swap, the coordinator stamps a new source generation, evicts the replaced preference handles, discards and rebuilds Search from the new source (so no stale/null-revision row survives), and requeues the generated-image catalog's restored chats for backfill while preserving rows, tombstones and locks (Robolectric Search-rebase and source-generation tests; the catalog requeue is an instrumented test — compiled in CI, run only on a device). The rebase is durability-gated: `onAuthoritativeChatSetReplaced` reports whether it completed, and `ChatRestoreManager` clears the restore journal (live and resume paths) only when it did — otherwise the verified swap stands but the `SWAPPING` journal and staging are kept so the resume path retries the rebase idempotently, rather than reporting a success that left a stale derived store (Search's `requiresRebuild` checks generation/policy/locale, not the restore source generation, so a Search index that survived a failed discard would otherwise never be rebuilt). Failure-injection tests cover both a Search discard that cannot delete the index and a restore whose rebase fails keeping the journal `SWAPPING`. The pre-replacement pending-operation gate is race-free: `settleOrRefuse` runs before staging, and the engine re-runs a read-only `pendingBlockNow` check INSIDE `CHAT_LIST_LOCK` immediately before quarantine, so a chat mutation that appeared between the preflight and the lock is caught and the restore refuses; provisional-conversation creation now also takes `CHAT_LIST_LOCK` (previously the one chat mutation that did not), so a provisional can never be half-created and swept while the restore holds the lock (a real concurrency test proves the creation blocks on the lock; a `pendingBlockNow` test proves a late provisional is caught). The live-path rebase is passed the manifest's full declared chat-id set, so a declared-but-empty chat's cached preference handles are invalidated too. `resumeIfPending` was moved ahead of generated-image catalog maintenance at startup. All unit and Robolectric tests execute green on `Android Checks`. **Still not done:** the fail-closed `UNRECOVERABLE` recovery state that offers verified retry/quarantine choices (awaits owner-approved wording); a full crash-matrix with process-death after every numbered 9.1 step; a terminal bound on rebase retries (a permanently un-rebasable derived store currently retries every start — non-destructive, since the live chat set is correct, but it belongs with the deferred fail-closed recovery state); the generated-image catalog requeue on a catalog that is merely locked during the restore is deferred to the post-restart maintenance rather than gated; the resume path invalidates cache from entry-derived ids only (harmless — an empty chat has no per-chat files to invalidate, and the restart is the real mechanism); and the coordinator's post-swap dependent-store work still runs inside `CHAT_LIST_LOCK` (consistent with the codebase's verified `CHAT_LIST_LOCK → SecurePrefs` order — not a demonstrated inversion — and moving it out would open a post-swap window where the chat set has changed but dependent stores have not yet been invalidated, so it stays put). |
| A source-contract test proves the engine has no reachable caller until the approved UI is implemented | **Met, engine-only.** `RestoreEngineHasNoReachableCallerTest` (unit CI) fails if any production source other than `ChatRestoreManager` reaches `restoreFromArchive`. `restoreFromArchive` has no production caller; the new `ChatSetReplacementCoordinator` is reached only from `ChatRestoreManager`, so the whole path is unreachable until the approved restore UI exists. `resumeIfPending` remains the only startup finisher and is inert while no reachable restore can leave a journal. |
| Disposable-install backup → mutate → restore → restart → compare | **Not started.** The coordinator it depends on now exists, but this requires a disposable arm64 device run the owner has not authorized. Unverified. |
| Owner approves the recovery wording before UI is added | **Not applicable yet.** No restore UI, no wording. The fail-closed `UNRECOVERABLE` recovery-state wording is deliberately deferred until the owner is ready to review it. |

**At the time of the 9.5 audit, Phase 9's engine and coordinator were built and
unit/Robolectric-verified but deliberately unreachable.** The lines above are
retained as that audit record. The later owner-verified Beta baseline is the
controlling current status below.

#### 9.6 owner-verified Beta baseline, September 7, 2026

The preceding 9.5 paragraph records the earlier engine-only gate, not the
current product baseline. The owner subsequently tested the isolated Beta on a
Pixel 8 and verified the current chats-only, replace-only Restore From Backup
workflow end to end: the temporary converter accepted the owner's unencrypted
legacy backup, produced a current Chats-Recovery ZIP without changing live
data, and that ZIP restored through the real restore path. Chat UUIDs remained
unchanged. An automatic blank startup placeholder did not block restore, while
a genuine user-created pending conversation remained protected. Restore errors
use the approved `Reason: Proper sentence.` form. Do not ask the owner to repeat
this completed test, and do not reopen Phase 9 architecture discovery.

## Phase 10 — Generated-image backup, health, and restore policy

**Owner decision required before implementation.** Phase 8 only prevents destructive catalog-loss behavior; it does not choose what backups promise to preserve.

### 10.1 Required owner choices

Present these choices with estimated backup size from a read-only inventory. Do not change storage until the owner chooses.

1. **Same-install recovery:** recommended—back up the encrypted `generated_images.db` and its required sidecars consistently, using its existing installation key. Restore it through the same verified/quarantined database machinery as other SQLCipher stores.
2. **Generated-image bytes:** choose one:
   - full: include all active gallery assets, including images retained after origin-chat deletion;
   - referenced-only: include only bytes still referenced by chats and explicitly disclose that gallery-only images are not recoverable;
   - metadata-only: smallest, but disclose that the catalog can restore records/placeholders, not missing image pixels.
3. **Portable data:** recommended—use a logical, versioned catalog export rather than copying the SQLCipher DB/key. Decide whether bytes accompany it.
4. **UI grouping/name:** decide whether generated images appear as their own Backup Status type or as an explicitly renamed image-data group. Do not silently fold them into the existing user/profile-image database label.

#### 10.1 owner decisions, September 7, 2026

- A portable backup must work across app builds, installations, and phones.
  This requirement applies to every restorable backup. Do not create or expose
  an installation-bound backup, even as an additional recovery artifact: a
  backup that becomes unusable when the original phone is destroyed would put
  the user's data at risk. The existing portable Recovery Code / Recovery Key /
  optional-password architecture is the approved basis for encrypted
  cross-install restore; encryption must never depend on a key available only
  from the source installation.
- Preserve **all active generated-image bytes**, including active Gallery-only
  images whose origin chat was deleted. Metadata-only and chat-referenced-only
  backup are rejected as the complete generated-image backup policy.
- Generated Images and Avatar/Profile Images are separate selectable data
  categories. Do not fold either into the other or into the existing
  profile-image-catalog-only Backup Status row.
- The permanent portable design must also carry the complete Avatar/Profile
  Images gallery: its catalog and every valid gallery image, including unused
  images. Image assignments remain properties of the identities that own
  them, not properties of the gallery category.
- The temporary legacy chat converter remains available for the owner’s only
  legacy source until the permanent importer supersedes it. Do not broaden the
  converter into that importer and do not remove it during Phase 10.

- Restorable backups may be encrypted or unencrypted at the user's choice.
  Password encryption is allowed for users who need privacy from people with
  access to their files, but the app must not require a password for users who
  do not trust themselves to retain one. Any encrypted restore dependency must
  be portable and clearly handed to the user.
- A human-readable data copy is a separate, deliberately non-restorable export.
  It remains valuable when a user wants to leave the app while retaining access
  to their own information. A later export-design pass should allow the user to
  select which supported categories appear in that readable copy; do not
  confuse it with or substitute it for the portable restorable backup.

The Phase 10 owner gate is resolved: implement portable-only backup and restore.

### 10.2 Implementation invariants after approval

- Add health/check/backup/restore coverage for `generated_images.db`; do not add such coverage for derived `chat_search.db`.
- Snapshot SQLCipher through a transactionally consistent method and verify the staged copy with the same key and integrity check before publishing it.
- A restore replaces catalog metadata and selected bytes as one journaled operation or rolls back both.
- Never restore a catalog row pointing outside the app's image directory; validate hashes, UUIDs, file sizes, MIME/type sniffing, and duplicate identities.
- Keep locks, tombstones, origin-deleted labels, and ownership semantics exactly unless separately approved.
- Do not add log payloads or wording while implementing storage behavior without the corresponding owner approval.

### 10.3 Required tests

- backup/restore with locked and unlocked images, copied references, deleted origins, tombstones, and gallery-only images;
- missing DB, wrong key, corrupt DB, missing byte, extra byte, partial package, interrupted snapshot, and interrupted restore;
- exact disclosure/behavior for the owner-selected byte policy;
- prove `chat_search.db`, its key, WAL, SHM, and journals are excluded from every backup and rebuilt after restore.

### 10.4 implementation status of record, September 8, 2026

- Portable recovery packages now carry a versioned logical generated-image
  catalog plus every unique active image byte, including locked images,
  copied/shared references, deleted-origin records, tombstones, and Gallery-only
  images. Hashes, UUIDs, safe in-app filenames, sizes, MIME signatures, schema
  version, duplicate identities, and exact missing/extra asset sets are checked
  before restore may mutate storage.
- Generated-image replacement is one private, journaled catalog-and-file
  transaction. Failure rolls both parts back; startup rolls back any durable
  non-complete journal, and an unreadable journal is preserved rather than
  guessed away. The engine has no production restore caller and is guarded by
  a source-contract test until the Phase 11.1 category transaction and screen
  are approved.
- Generated-image health checking distinguishes never-created, available,
  locked/unavailable, needs-recovery, and corrupt states. A never-created check
  does not provision an empty database; a missing previously provisioned store
  and a corrupt store remain fail-closed.
- Manual and automatic Recovery Backups use the same portable protected or
  unencrypted package. Protected packages depend only on the portable Recovery
  Code/Key and optional password route, never on a source-device-only restore
  key. The retired installation-bound writer has no production caller. The
  temporary legacy converter remains present and narrow.
- Portable packages also carry the complete Avatar/Profile Images catalog and
  every valid content-addressed gallery JPEG, including unused images. Missing,
  altered, non-JPEG, duplicate, or malformed catalog assets fail the backup
  instead of publishing a catalog without its pixels. Applying that category,
  assignment dependencies, and protected-retention rules remain deliberately
  at the Phase 11.1 cross-category design gate; this Phase 10 work does not add
  an early category UI or change any identity assignment.
- The package artifact allowlist rejects `chat_search.db`, its key, WAL, SHM,
  and journal names. Existing chat replacement tests prove Search is discarded
  and rebuilt from restored authoritative chat data.

## Phase 11 — Portable chat restore/import format

**Active implementation phase as of September 8, 2026.** The owner approved
the replacement/merge behavior, category boundaries, transaction boundary,
folder handling, missing-category behavior, and wording direction below. Keep
this work on `claude/phase-9-replacement-coordinator-ebnptm`. Do not merge it to
Main and do not turn it into legacy compatibility cleanup.

**Owner decision, September 4, 2026 — replace-versus-merge is a user choice.**
The top-level question item 3 left open is now decided: on every restore the
**user chooses** whether the backup **replaces** the current chats or is
**merged** into them. Both modes ship; the app does not pick one silently. The
owner's reasoning: the user keeps agency, and because the backup file still
exists, a choice that goes wrong can be recovered by taking a fresh backup and
restoring again. This rests on the stable, immutable UUIDs now carried by chats
and their assets: a merge decides "is this same item already here?" by identity,
not by title. Restore itself is a locked "please wait" operation in both modes;
the app blocks reads and writes to every selected category for its duration.

1. Define `chat-logical-v2`. It must include every folder referenced by a
   backed-up chat as well as each row's folder assignment, stable chat ID,
   title metadata, history, and per-chat settings. Continue excluding
   credentials such as `api_key`. Do not include empty folders: a folder is
   backup data only when at least one backed-up chat belongs to it.
2. Keep a documented v1 reader policy:
   - preserve its chat IDs;
   - restore its chats as unfiled while retaining every recoverable chat field;
   - never fabricate folders solely from IDs;
   - report what could not be restored before committing.
3. Replacement vs. merge is decided (see the owner decision above). The user
   chooses a mode independently for each selected category where merging is
   meaningful. A single global mode must not force unrelated categories into
   the same behavior.
4. Merge collisions use these owner-approved rules:
   - same stable ID and identical content: skip the duplicate;
   - same stable ID and different content: keep the current item and report
     the conflict; never assign a new ID silently;
   - when two versions of one chat are otherwise identical and one history is
     an exact prefix of the other, keep the version with the additional
     messages;
   - apply the same keep-current-and-report identity rule to Companions,
     Glamours, Roleplay Characters, and every other stable-ID category;
   - a user who wants the backup's conflicting version can choose Replace.
5. A merge must validate duplicate/malformed message IDs and chat IDs without changing the identity of an existing chat. Never derive a new chat ID from a mutable title.
6. Folder IDs are immutable across rename and restore. During Merge:
   - matching folder ID means the same folder; keep that identity and merge its
     chat membership under the normal item-collision rules;
   - a backup folder whose name matches a current folder case-insensitively but
     whose UUID differs requires an explicit three-action dialog: **Cancel**
     on the far left, **Merge** next, and **Create New Folder** on the right;
   - Merge maps the backup folder's chats into the current same-name folder
     without removing current chats;
   - Create New Folder keeps the backup folder's UUID and asks for a different
     valid name only if the duplicate-name rule requires it;
   - Cancel cancels the complete restore before any selected category changes;
   - do not offer a fourth "put in main chat" option. Older backups without
     folder definitions restore their chats as unfiled.
7. Use the Phase 9 authoritative-set replacement coordinator for replacement.
   Build an equally journaled coordinator for merge; do not write directly
   from an Activity.
8. Keep `chat_search.db` out of the package and rebuild it. Export generated-image data only according to the Phase 10 decision.
9. Round-trip tests must cover v1, v2, hash IDs, UUIDs, missing names, duplicate titles, folder references, settings types, message IDs, generated-image metadata, locked/corrupt source files, cancellation, and process death.

### 11.1 Final destination: one selectable multi-category package

**Owner decision, September 5, 2026:** portable restore is not ultimately a
chats-only feature. The final backup format and restore experience must be able
to carry the owner's complete recoverable app data, with independently
selectable categories including chats, companions, roleplay, model rules,
memories, and lorebooks. The format may be implemented category by category;
building and proving chat replacement first is an implementation order, not a
reduction of the final product scope.

The restore screen presents the categories contained in the selected package
as ordinary on-screen checkboxes above **Restore From Backup**, not in a
category-picker dialog. Every category is selected by default (the effective
"All" choice), and the user may clear individual categories before proceeding.
A category absent from the selected package must be named exactly. The dialog
offers **Cancel** on the far left and **Restore Available Categories** on the
right. Nothing is silently unchecked. Continuing explicitly removes only the
missing categories from this run and restores the available selected
categories. This exists primarily for valid older Recovery Backups created
before newer categories were available; normal current Recovery Backups still
aim to contain every supported category.

Replace-versus-merge remains a user choice. The selected mode applies only to
the selected categories, and the confirmation must identify those categories
rather than imply that unselected app data will change. Each category keeps a
separately testable validation and restore engine beneath the unified package
flow. Chat replacement uses the Phase 9 coordinator; chat merge and the
category-specific merge rules remain Phase 11 work.

All selected categories form one transaction. Validate and stage every
selected category and all required dependencies before changing live data. If
any selected category cannot restore safely, change nothing. After mutation
begins, any failure rolls every selected category back. No narrow category
implementation may describe itself as the completed backup/restore product.

**Owner decisions, September 7, 2026 — category boundaries and future screen
copy direction:**

- **Glamours are their own restore category.** Never place them inside
  Roleplay. A Glamour represents the user to the AI and is not necessarily a
  fictional or fantasy identity.
- **Generated Images** and **Avatar/Profile Images** are two independent
  categories. Selecting Avatar/Profile Images restores the complete avatar
  gallery, including unused images, but does not change which image is
  assigned to any Companion, Glamour, Roleplay Character, or default identity.
- Restoring an image-bearing identity must preserve its assigned image without
  requiring the complete Avatar/Profile Images gallery. Therefore a selected
  Companion, Glamour, or Roleplay category carries only the image assets
  referenced by its selected records as required dependencies. Selecting the
  gallery category is what requests all gallery images; restoring three
  Companions must not silently import fifty unrelated gallery images.
- The same dependency rule applies to chats and generated images: Chats carry
  the generated images required by the selected chats; selecting Generated
  Images requests the complete generated-image gallery, including Gallery-only
  items.
- A gallery-only replacement must not break identities outside the selected
  categories. Any current image still referenced by unselected data is
  protected from deletion and the restore result must disclose that it was
  retained.
- Normal category checkboxes and their one-sentence explanations live directly
  on the Restore screen above the Restore button, never in a category-picker
  dialog. Preserve this concise content model for the future wording pass:
  - **Chats:** chats plus the generated images used in those chats;
  - **Generated Images:** the complete generated-image gallery, including
    Gallery-only images;
  - **Companions:** companions plus the pictures assigned to them;
  - **Glamours:** Glamours plus the pictures assigned to them;
  - **Roleplay:** roleplay data plus assigned Roleplay Character pictures;
    Glamours are not included;
  - **Avatar/Profile Images:** the complete avatar-image gallery, including
    unused images; assignments are not changed by this category.
- **Activation Prompts** and **System Prompts** are separate selectable
  categories. Do not silently bundle either into Companions or Roleplay.
- Add **Model & Endpoint Settings** as a separate category. It carries portable
  endpoint and model definitions, favorite models and their settings, preferred
  providers and provider order/allow/ignore/routing choices, and other
  non-secret model configuration required to recreate the saved setup. It must
  never contain API keys, tokens, passwords, credentials, or device-bound key
  material. **Model Rules** remain their own category.
- Credentials remain device-local during Model & Endpoint Settings restore.
  Restore must not read, write, export, or delete the encrypted credential
  store. A restored endpoint with the same stable ID continues to use any
  credential already configured on that device; a new endpoint has no
  credential until the user supplies one.
- **Memories** and **Lorebooks** remain independent categories.
- Category explanations, replace-versus-merge presentation, confirmations,
  conflict reports, and errors are maintained in
  `phase-11-backup-restore-copy.md`. The owner authorized concise, direct,
  sentence-structured technical-writer copy and Title Caps for labels/actions.

### 11.2 Recovery Backup and Restore Data screen

Move the destination out of the Memory area. The main Settings screen has one
navigation row titled **Backup & Restore**, replacing the existing **Memory
Backup & Restore** row in the Memory section. Reuse the approved shared
navigation-row style. Place it immediately above **Alerts, Errors & Logs**.

The destination keeps **Backup Status** first and **Database Integrity**
second. The rest of the visible screen is reorganized exactly as follows:

1. **Backup** section title.
2. The complete existing **Automatic Backups** controls and behavior.
3. The existing Recovery Backup explanation, protected/unencrypted summaries,
   recovery-type dropdown, and **Create Recovery Backup** button. Normal manual
   and automatic Recovery Backups contain every available supported category
   whenever the complete package can be validated; they are not category-
   limited backup files.
4. **Human-Readable Chat Backup**, retaining its current controls as the first
   readable export. Expand the readable export into user-selectable supported
   content in a dedicated follow-through within this phase. It remains a
   non-restorable, app-independent copy and must never be presented as a
   Recovery Backup.
5. The temporary **Convert Legacy Chat Backup** button at the end of Backup,
   after Human-Readable Chat Backup. It remains visible for the owner until the
   old pre-change installation has been safely migrated and the app is
   finished. Do not remove or hide it during Phase 11. Its existing dialog copy
   may remain temporarily inaccurate rather than spending this phase rewording
   a one-user bridge.
6. **Restore Data** section title.
7. The on-screen category checkboxes, explanations, and per-category mode
   controls where meaningful.
8. One **Restore From Backup** button for unified portable category restore.
9. The existing **Type of Database to Restore** dropdown followed by the
   existing **Restore Database** button at the bottom of Restore Data. This
   direct database-recovery flow remains distinct from portable category
   restore.

Remove the visible **Portable Data Copy**, standalone **Companion & Roleplay
Backup**, and old chats-only restore button from this page because their
portable data belongs in normal Recovery Backups and their restore behavior
belongs in the unified category flow. Preserve the temporary legacy converter
visibly under Backup until the owner's migration is complete. Preserve the
database-type restore selector and button at the bottom of Restore Data.

Do not display Reset on this page. Keep its backend wiring intact for its
approved future destination; this layout change is not permission to delete or
disable reset behavior elsewhere.

There is no separate encrypted/unencrypted dropdown for restore. The selected
package declares its protection. An unencrypted package proceeds through
damage validation; a protected package asks for an available portable unlock
method (Recovery Code, Recovery Key file, or configured password) and never
depends on the source device.

### 11.3 implementation status of record, September 9, 2026

- `chat-logical-v2`, its strict v1/v2 reader, immutable folder definitions,
  exact-prefix longer-chat rule, stable-ID conflict reporting, and the three
  folder-collision outcomes are implemented below a journaled chat restore
  coordinator. The current-item-wins merge path never mints replacement IDs.
- A generic selected-category transaction validates and stages every selected
  participant before live writes, records each participant before its apply
  begins, rolls applied categories back in reverse order after failure, and
  has process-death recovery tests. This is the required outer transaction;
  category-private journals remain responsible for atomicity inside one
  participant.
- Normal protected and unencrypted Recovery Backups now embed the existing
  Companion & Roleplay archive, the full Generated Images logical catalog and
  bytes, the Avatar/Profile Images catalog and bytes, chats, memory and
  lorebook snapshots, and credential-free Model & Endpoint Settings whenever
  those sources validate. Package inventory distinguishes categories that are
  present from categories missing in valid older packages.
- Model & Endpoint Settings has a strict credential-free codec, backup writer,
  stable-ID merge planner, restore participant, and tests proving that its
  backup/restore seam does not touch endpoint credentials. Existing device
  credentials remain associated with the same endpoint ID; new endpoints
  receive no credential.
- Generated Images now has stable-ID merge planning and a selected-category
  participant that stages both desired and exact rollback catalogs/assets.
  Replace planning retains and reports current images required by unselected
  data. A physical filename collision with different content fails before
  mutation. Production dependency collectors protect generated images used by
  selected chats and current images still referenced by unselected data.
- All twelve selectable categories now have production restore participants:
  Chats, Generated Images, Companions, Glamours, Roleplay, Avatar/Profile
  Images, Activation Prompts, System Prompts, Model & Endpoint Settings, Model
  Rules, Memories, and Lorebooks. The bundled identity archive is filtered
  into genuinely selective category plans, and referenced image, memory,
  lorebook, endpoint, model, and folder dependencies are validated before any
  live category changes.
- The main Settings row and Backup & Restore screen use the approved visible
  order. The Restore Data section has twelve on-screen category rows, selected
  by default, with concise explanations and independent Merge/Replace controls.
  The legacy converter remains visible under Backup, direct database restore
  remains at the bottom, and Reset plus retired standalone flows retain hidden
  wiring. The unified Restore From Backup action is enabled and drives package
  inspection, protection-aware unlock, explicit missing-category consent,
  folder decisions, destructive confirmation, locked progress, and a final
  conflict/result report.
- The Human-Readable export now has an on-screen content selector and can write
  app-independent logical chat data, generated images, identities and their
  assigned pictures, the complete profile-image gallery, credential-free model
  settings, memories, Model Rules, and lorebooks. It remains separate from a
  Recovery Backup and is deliberately non-restorable.
- Startup recovery enters through the same outer selected-category transaction
  journal before normal app initialization. Each database-backed participant
  records whether its store existed before staging, so rollback after process
  death restores both the prior contents and the prior absent/present state.
  Focused tests cover the marker and an actual participant rollback.
- Phase 11 is implementation-complete when the exact final branch commit passes
  the full unit/build/Beta/instrumentation-compilation workflow. Keep it on the
  working branch for Phase 12 owner-data rehearsal; do not merge it to Main.

### 11.4 post-review correction plan, September 9, 2026

The owner authorized professional product and implementation judgment for the
Phase 11 review findings, excluding review item 12. Apply these corrections on
`claude/phase-9-replacement-coordinator-ebnptm` without merging to Main:

1. Restore results must distinguish three truthful outcomes: the previous data
   was fully preserved, the selected data was restored but cleanup remains
   pending, or rollback failed and the live state may be mixed. Only the first
   outcome may say that nothing changed. A failed rollback keeps its recovery
   journal and staging for the next recovery attempt.
2. User-facing failures name the category that failed when known and use
   translatable sentences, never lowercased enum constants. Chats expose the
   validator's specific safe cause without displaying message contents,
   credentials, internal paths, or raw identifiers.
3. The folder-collision action order is exactly **Cancel | Merge | Create New
   Folder**. The implementation must verify rendered button placement, not only
   declaration order.
4. Category presence means that the backup format deliberately represents the
   category, including the valid state of having zero items. It does not mean
   that at least one record happens to exist. Current backups carry an explicit
   category inventory so “intentionally empty” is distinguishable from “this
   older backup never included that category.” Replace can therefore restore an
   empty category; Merge treats it as a no-op. Older packages without the
   explicit inventory retain their compatible artifact-based interpretation.
5. Current Recovery Backups explicitly represent every supported category even
   when Generated Images, Memories, Model Rules, or Lorebooks have no records.
   The missing-category dialog is reserved for genuinely absent categories,
   primarily older supported package layouts.
6. Remove the two unapproved selected-category recovery log lines. A pending
   recovery remains fail-closed for startup work that could observe or save a
   mixed state, but it must be visible to the user and retryable; it must not be
   an indefinite silent condition detectable only through a log.
7. Every category row uses the approved **Restore Mode** label-plus-value
   presentation. The credential note appears whenever Model & Endpoint Settings
   is selected.
8. Merge is meaningful for all twelve current categories because each carries
   a collection or stable-identity record set. System Prompts merges the saved
   prompt collection; it keeps the current selection when one exists and uses
   the backup selection only when the device has none. No current category is
   forced to Replace-only. The row component must nevertheless represent mode
   capability explicitly so a future non-mergeable category cannot accidentally
   inherit a Merge choice.
9. A successful restore and its Restore Report are separate dialogs. The report
   uses neutral introductory wording that covers identity conflicts, longer chat
   histories, protected images, and other disclosed restore decisions without
   falsely describing all retained items as conflicts.
10. Update `ui-style-guide.md` (screen coverage section) with the current Backup & Restore screen and
    `RestoreCategoryView`. Disabled appearance must come from shared/theme-aware
    state styling, not a hardcoded Kotlin alpha.
11. Remove the inert duplicated Automatic Backups, old restore-type, and old
    restore-button XML. Preserve only the live controls and the intentionally
    retained hidden backend wiring already required by Phase 11.

Acceptance requires focused regression tests for each behavior above, the full
repository build gate, a pushed commit, and green GitHub Actions on that exact
commit. Runtime appearance remains subject to the owner's later Beta/device
review and must not be claimed from source tests alone.

## Phase 12 — Owner-data rehearsal and final Main gate

This is the first point at which the owner's installed corpus participates, and only after a verified backup exists.

1. Any early owner inspection uses the separate-install Phase 8.5 Beta. Never install the reviewed branch over the working pre-release. Remember that the Beta cannot read or validate the working app's private corpus.
2. Before any eventual in-place candidate upgrade over the owner's only data:
   - create and verify a portable Recovery Backup that can be restored after
     reinstalling the app or on another device;
   - create and verify a Human-Readable Chat Backup in JSON mode;
   - copy at least one verified artifact off the phone/app-private storage.
3. Never begin by restoring over the only copy. First restore a duplicate fixture/disposable installation and compare:
   - chat count and stable IDs;
   - per-chat message counts/fingerprints;
   - names, pins, timestamps, modes, folders, and settings-key counts;
   - generated-image catalog/file counts under the chosen policy;
   - memory/lorebook/profile-image counts where included.
   Do not record message contents, database keys, or credentials in test logs.
4. On the owner's upgraded installation, test read-only/open behavior first. Rename one disposable test chat and create one new test chat; verify the legacy chat keeps its old ID and the new chat keeps its UUID across restart.
5. Run Search rebuild and verify representative legacy/new title and message results without rewriting histories.
6. Run the complete accepted restore rehearsal only when the owner chooses to do so and a second verified backup remains untouched.
7. Final candidate gate:
   - Phase 8 complete;
   - Phase 9 complete if restore is reachable, otherwise reachability is mechanically blocked;
   - Phase 10 behavior matches the recorded owner choice;
   - all automated checks green on the exact candidate commit;
   - arm64 runtime checks recorded;
   - owner confirms the on-device acceptance result before Main.

## Instructions for the next implementation session

Use this exact order; do not jump to the restore UI:

1. State which numbered Phase/item you are implementing.
2. List the exact files you expect to change.
3. Restate whether the item changes legacy data, deletion policy, logging, or visible wording.
4. If it does, stop and obtain the specific owner approval before editing.
5. Add/fail the named regression test first where practical.
6. Make the smallest scoped code change.
7. Run the item tests, then the full build gate.
8. Report exact commands and results, including tests that were only compiled versus run on Android.
9. Do not mark a phase complete while any exit-gate bullet is unproven.
