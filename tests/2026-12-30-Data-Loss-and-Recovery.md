# Data Loss and Recovery · December 30, 2026

## Activation Decision

Keep encrypted preferences authoritative. Independent access to an existing protected backup after the local secret is lost remains a release concern whenever the owner cannot find a working credential. A successful capture alone is insufficient for activation. Keep application encryption, original files and backup protections. No production conversion, new key scheme, scheduling change or rotation policy. [PR #404](https://github.com/SoulPhosphor/speak-gpt/pull/404) corrects only the approved automatic backup hint. The recovery code, key file and optional password remain unchanged. Only synthetic GitHub emulator fixtures were used. See [screen measurements](2026-12-30-Chat-Opening-and-Input.md) for the separate performance decision.

## What Each Key Protects

* The current chat list, histories and settings use [SecurePrefs](../app/src/main/java/org/teslasoft/assistant/preferences/SecurePrefs.kt). The default Android Keystore master key protects encrypted preference keysets. The inactive chat store uses a separate random passphrase held by [DatabaseKeys](../app/src/main/java/org/teslasoft/assistant/preferences/memory/DatabaseKeys.kt) through EncryptedPreferences. Memory, documents and indexes have distinct entries. Both preference helpers use the default AndroidX master key. Separate entries do not guarantee independence from loss of that master key.
* [ChatSources](../app/src/main/java/org/teslasoft/assistant/preferences/chatstore/ChatSources.kt) checks file identity, key and recovery state before borrowing the retained helper. An explicit missing key closes the retained handle and prevents new reads. A missing key with an existing database must never cause creation of a replacement over that file. The [direct installer](../app/src/main/java/org/teslasoft/assistant/preferences/backup/portable/ChatDatabaseRestore.kt) requires the live file to be absent before creating a new key in that case. It also refuses an unavailable key. Temporary access problems warrant preserving all files and retrying after unlock.
* The portable writer exports **logical chats**. A recovery code unlocks the protected package. It is not a second credential for the original chat database. Some other categories, including the memory snapshot, carry database key material inside the package. A plain package can therefore disclose sensitive material even where an individual inner file looks encrypted. API credentials are deliberately excluded.
* [RecoveryKeyStore](../app/src/main/java/org/teslasoft/assistant/preferences/backup/portable/RecoveryKeyStore.kt) stores the local recovery secret under encrypted preferences. Independent recovery requires an external code, its key file or a password configured for that package. The key file contains the recovery secret. Store it separately from the backup and outside the installation. An in-app confirmation marker proves a past step, not present possession. A backup on the same phone may survive an app failure but cannot protect against loss of the phone itself.
* The manifest sets android:allowBackup to false. No operating-system restore is assumed. Journals handle interrupted publication and rollback. They are not a maintained independent key backup. Preserved pre-migration files can predate later edits and share the master-key dependency. No independent path to the latest contents of an already orphaned chats.db was identified.

## Permanent Chat Key Loss and Clean Install

[Run 2 job](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52700040434/job/163099707153) · [Raw records](2026-12-30-Protected-Recovery-Run-2.txt) · [Assertions](https://github.com/SoulPhosphor/speak-gpt/blob/13cc3147fceea3b579a66e3c5d4eda3222871956/app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/IndependentRecoveryTest.kt) · [Transfer protocol](https://github.com/SoulPhosphor/speak-gpt/blob/13cc3147fceea3b579a66e3c5d4eda3222871956/.github/workflows/storage-investigation.yml). Android 15, x86_64, 256 MiB managed heap. Disposable debug build of cf052d3. The extra drills and workflow live on test commits only.

1. Created synthetic preferences, migrated on the emulator, checked database integrity, exact history and metadata, then froze a protected package and an independently generated recovery code. Appended a seventeenth message to a 16-message chat. Three later captures were for sizing only. Only the frozen package was eligible for restore.
2. Permanently removed the chat key entry with the helper still open. Reading failed, the retained connection closed, creation of a substitute key was refused, and another backup did not succeed. The key stayed absent. The database hash taken after closure stayed identical through the refused operations. The frozen package also retained its original hash. The original chat key was never reinstated.
3. Copied only that file and code to private temporary runner storage. Uninstalled both packages, installed fresh APKs, cleared the target, copied the two inputs back and byte-checked them. The test regenerated expected results from constants and bundled fixtures, never using them as restore inputs. Temporary transfer files were removed. A real recovery code belongs in a separate safe location.
4. Confirmed empty chats and absence of the test memory and persona. A wrong secret failed. The saved code authenticated the package. Extraction, semantic validation, source-generation check and unified replacement into encrypted preferences succeeded. Restore through comparison took 6,134 ms. The original chat database key remained absent.

| Checked After Reinstallation | Result |
| --- | --- |
| Seven same-title chat IDs in order | Exact list and histories, including two equal histories with identical message IDs, a never-saved chat and a saved empty chat |
| Folder, pin, custom field, chat settings | Preserved, including experimental mode and persona ID |
| Response-group PNG and PDF | Matched both attachment files byte for byte at referenced paths |
| Memory and relationships | Exact content and source record targeting the original chat and message, linked to the restored companion |
| Outline and tag | Exact settings and parsed Unicode text |
| Staged detached document | Both revisions and ID preserved under a remapped owner referenced by the chat |
| Companion | ID, name, prompt, auto-load setting and memory association verified |
| Message written after capture | Absent, as expected. All 16 earlier messages survived |

This proves the tested logical contents can survive loss of the chat key. It also demonstrates the loss window directly. It does not establish coverage for every optional setting, active document editing, different app versions, password-only packages, device transfer hardware, provider outages or a missing recovery secret. The test used the production package and restore code, bypassing picker screens. It does not supply a credential for the orphaned file.

## Frequency and Incremental Cost

The first protected captures took 8,995 ms for preferences and 4,635 ms for the migrated store, at 680,077 and 680,078 bytes. Single ordered captures cannot establish a speed advantage. Repeating full protected captures with the extra message took 10,123, 4,956 and 3,677 ms at 680,102 to 680,109 bytes. The timing includes package creation, excluding transfer to an external provider. Retaining each file consumes its full size even when the difference between successive file lengths is tiny.

Illustration for 30 days using medians of 680,108 bytes and 4.956 seconds per capture. Assumes every interval creates a new file of the same size, all succeed, none are removed, and loss is uniformly timed. Decimal MB. The last two schedules are hypothetical.

| Interval | Mean Exposure | Files | Retained MB | Cumulative Capture Minutes |
| --- | ---: | ---: | ---: | ---: |
| Daily | 12 hours | 30 | 20.4 | 2.5 |
| Hourly | 30 minutes | 720 | 489.7 | 59.5 |
| Every 15 minutes | 7.5 minutes | 2,880 | 1,958.7 | 237.9 |

A payload-only probe measured three gzip encodes per shape. One new message took 605 raw bytes, 89 compressed bytes and median 316 microseconds. The changed chat took 70,237 raw bytes, 4,784 compressed bytes and median 656 microseconds. With one such update per hour, 720 changes would add about 64 KB of rows or 3.44 MB of chats before full bases, metadata and protection. The repeats compress very well. Images, PDFs, high-entropy edits, deletions and changes to other stores have different costs. These are sizing experiments. No incremental format, security mechanism or scheduler was implemented. Full scan, encryption, authentication, dependency checks, provider writes, restore times, battery and contention would need measuring on an approved design.

## Master Key Loss and Automatic Recovery

[Run 4 job](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52701427207/job/163104220228) · [Raw records](2026-12-30-Automatic-Recovery-Run-4.txt) · [Test source](https://github.com/SoulPhosphor/speak-gpt/blob/cfe156c241f4d9fd2e8660d67ca4e9494d0570d1/app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/IndependentRecoveryTest.kt) · [Uninstall and transfer](https://github.com/SoulPhosphor/speak-gpt/blob/cfe156c241f4d9fd2e8660d67ca4e9494d0570d1/.github/workflows/storage-investigation.yml).

The app used encrypted preferences on a different disposable installation. The real automatic writer used a debug DocumentsProvider on the emulator. Missing and unconfirmed recovery credentials each produced a source failure and no destination file. With confirmation, the writer published a 680,081-byte protected ZIP in 9,551 ms and recorded the legacy source. The harness saved the file and code outside the installation before deleting the AndroidX default master alias and checking its absence. It never reinstated that key.

After force-stop and process restart, chat storage reported locked. The encrypted chat-list file had its pre-loss hash. The recovery credential and memory key were unavailable. This is a shared dependency even with chats.db disabled. A reinstall and clean restore from the automatic ZIP and external code passed the same content and relationship checks, including rejection of a wrong secret. Restore through comparison took 8,383 ms. The test did not depend on any original preference file, installation key or OS backup. It exercised the writer and verified restore path directly, not the scheduler or UI. It did not inspect every encrypted file after key loss.

The presenter test also supplied a successful timestamp of 1 ms after the epoch and a reachable folder. The scheduler deemed a daily backup due, while the status remained SUCCESS. An old successful attempt cannot establish that recent work is protected.

## Loss of the Editable Document Key

[Run 6](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52702303822/job/163107066177) · [Raw records](2026-12-30-Document-Recovery-Run-6.txt) · [Assertions](https://github.com/SoulPhosphor/speak-gpt/blob/cdf7cd5fcee1a9012246b4bd7393bc64a757bf69/app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/IndependentRecoveryTest.kt).

A separate database-backed fixture opened an available document into encrypted editable storage, verified its two revisions and checked that staging had been cleared. Four protected automatic writes, including the local test provider and destination verification, took 6,229, 9,559, 5,217 and 4,438 ms. Median 5,723 ms. Four files consumed 2,720,321 bytes. Each earlier file retained its hash. Each successful receipt matched the installed database identity and included a generation.

With the header connection retained, the test permanently removed the document key entry. Header access failed, the next backup was refused, the four files and last receipt stayed unchanged, and no replacement key appeared. After reinstall, the fourth package restored through the exact staged document comparison, but the immediate attempt to open the document via the editor failed at line 304. That run failed. A successful comparison on disk alone does not prove that a reopened chat can use a document.

The [normal restore coordinator](../app/src/main/java/org/teslasoft/assistant/preferences/backup/portable/UnifiedPortableRestoreCoordinator.kt) guards writes and requires process restart after publishing the new preferences. Run 6 called the lower-level transaction directly and attempted editor access in the pre-restart process. [Run 7](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52703902818) tests that distinction using the restart marker and two actual process restarts.

[Run 7 records](2026-12-30-Document-Recovery-Run-7.txt) · [Assertions](https://github.com/SoulPhosphor/speak-gpt/blob/80d395564dad97c6b9e98c1c6e84360f3cdbf553/app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/IndependentRecoveryTest.kt) · [Restart protocol](https://github.com/SoulPhosphor/speak-gpt/blob/80d395564dad97c6b9e98c1c6e84360f3cdbf553/.github/workflows/storage-investigation.yml).

**Run 7 passed.** With the proper journal location and process guard, the pre-restart process was blocked and saw zero cached rows while the disk comparison found seven published rows. The first fresh Android process read all seven via ChatPreferences, verified ordered message IDs, both attachments, profile and memory links, then moved both document revisions from staging to editable storage. The next fresh process read all seven and the exact same document with no staging left. The previous failure was an invalid test of an obsolete process. Preserve the restart requirement. No production workaround is warranted.

The four protected automatic packages took 8,018, 11,225, 5,881 and 5,120 ms. The document key loss refusal, prior-file hashes and unchanged receipt all passed again. Clean restore through comparison took 8,107 ms. Across eight automatic writes in runs 6 and 7, median time was 6,055 ms for about 680 KB per package including local destination verification. This is two small fixtures on local emulator storage. Remote storage, battery impact and scheduler reliability remain unmeasured.

## Finding the Recovery Credentials

The current path is Settings → Backup & Restore → BackUp Options → Recovery Type → Protected Recovery → Create Recovery Backup. The choice summaries explain that unencrypted recovery needs no code and that anyone with the file can read it. Selecting protection and pressing Create starts the protected flow. These findings come from the layouts and event handlers. No personal installation or credentials were inspected.

* [RecoveryBackupActivity](../app/src/main/java/org/teslasoft/assistant/ui/activities/RecoveryBackupActivity.kt) generates a random recovery secret on first setup. The code displays it in eight groups of four characters. The person can copy the code, save a recovery key file, and optionally add a password. Confirmation requires entering the code. An unconfirmed setup offers the same code again.
* [RecoveryKeyFile](../app/src/main/java/org/teslasoft/assistant/preferences/backup/portable/RecoveryKeyFile.kt) encodes that same secret in a file. Saving is a separate choice. The suggested filename with the current brand is **Backup-Recovery-Key.json**. A protected package and a key file are different files. Current suggested manual and automatic names include Protected or Unencrypted. Files can be renamed. [The restore screen](../app/src/main/java/org/teslasoft/assistant/ui/activities/MemoryBackupRestoreActivity.kt) inspects package metadata and offers the password option only if present. The code or the key file suffices. A configured password gives another unlock route only for packages that include that password option. An ordinary phone unlock code does not serve as a backup recovery code.
* After confirmation, choosing protected recovery goes straight to package creation. No persistent screen for viewing the existing code, saving another key file or checking independent access was found. An automatic file can be valid while its owner has no usable external credential. A successful protected background run shows that the app could read the local secret at that time. No password reset was found that can unlock an existing protected package once all independent credentials and local access are lost. There is no evidence here about the protection or recovery credentials of any personal backup.
* Preserve both recovery methods. For owner discussion, consider a clearly visible access check that verifies a credential against a chosen package without replacing data. Separately consider reauthentication before revealing or re-saving the **existing** secret while the installation still has it. Generating a different secret would not unlock older backups. Management controls, verification UI, defaults and credential handling remain unchanged. The approved hint correction is separate.

## Automatic Backup Exposure

[BackupOptionsActivity](../app/src/main/java/org/teslasoft/assistant/ui/activities/BackupOptionsActivity.kt) records the manual recovery type **when the dropdown selection changes**, even if Save As never completes. [AutoBackupController](../app/src/main/java/org/teslasoft/assistant/preferences/backup/AutoBackupController.kt) reads the same value at execution. The default is protected. Selecting unencrypted recovery for a single manual operation also affects future automatic files until changed back. This is deliberate existing behavior with a privacy risk. A readable chat export is a separate feature.

[AutomaticPortableBackupWriter](../app/src/main/java/org/teslasoft/assistant/preferences/backup/AutomaticPortableBackupWriter.kt) requires confirmed setup and readable key material for protected runs. It does not downgrade on failure. It builds a full package, checks the temporary destination against the staged hash, publishes by rename and rechecks the final bytes. Earlier files are retained. The five-file planner is not active on this path. The receipt contains source identity, generation when applicable and time. It does not attest that the backup is still accessible or that the owner still has the credential. A failed receipt commit can leave an older receipt. Never infer permission to delete originals from a timestamp alone.

### Time at Risk

[Scheduler](../app/src/main/java/org/teslasoft/assistant/preferences/backup/AutoBackupScheduler.kt) · [Worker](../app/src/main/java/org/teslasoft/assistant/preferences/backup/AutoBackupWorker.kt) · [Constraints](../app/src/main/java/org/teslasoft/assistant/preferences/backup/AutoBackupScheduling.kt).

Daily, weekly, biweekly and monthly use 1, 7, 14 and 30 elapsed days. Daily is the default frequency when enabled. Under ideal regular completion and uniformly timed loss, average unprotected history is half the interval. A daily file implies 12 hours on average, almost 24 just before the next capture. Actual exposure runs from the most recent **recoverable snapshot**, and has no fixed upper bound. Device idle, ongoing speech or hands-free use, foreground activity, scans, revoked folder permissions, space shortages and failures can extend it. Starting a backup does not protect a later edit.

Android WorkManager has a 15-minute minimum for periodic jobs and execution can be delayed by constraints. An hourly setting alone cannot guarantee hourly recovery. Frequent complete files incur repeated scans, key access, verification and destination I/O. With rotation disabled, storage grows with every successful file.

### Failure Visibility

* Both backup screens show last success and size, next due, folder pause and failure categories. The in-progress notification is removed when the pass ends. A three-failure policy is checked in Memory Backup and Restore. This does not ensure an account owner sees a missed run promptly.
* The presenter has no current-time input. It can still display success with a past due date. A retry label is derived from failure state while the worker has bounded retries. A lost folder grant pauses attempts. A missing, unconfirmed or unreadable recovery credential maps to a generic source failure, obscuring the corrective action. Nothing-to-back-up can advance the schedule with zero bytes and no new recovery file.
* The active [automatic section](../app/src/main/res/layout/section_automatic_backups.xml) references backup_auto_hint, which at eccf4cf described installation-only recovery. The controller uses a portable package. The correction in #404 explains protection selection and external credentials. It does not prove that the person can locate them. The automatic control can be enabled with a destination before protected setup is confirmed.

## Reliability and Privacy

Android file-based encryption protects default credential-encrypted storage before first unlock. The app sandbox still isolates files after unlock. Android-only storage would remove the additional chat passphrase dependency for that file and its cold opening cost. It would not solve uninstall, lost hardware, corruption, accidental deletion, missing backups or independently locked memories and documents. A copied database readable outside the device would lose SQLCipher's additional protection.

Application encryption adds protection against disclosure of copied files and detects invalid encrypted pages. It adds a key dependency and cold-start work. An attacker controlling the live, unlocked app may still access decrypted data. Hardware-backed protection depends on device support. Neither emulation nor timing data estimates how often real devices lose keys. A recovery strategy should account for the impact without assuming a frequency.

## Options Requiring Approval

1. Give automatic recovery a separate protected policy. Keep existing protected copies. A one-off manual selection should leave automatic protection intact. Require independently recorded recovery credentials and a verified first file before indicating protection is current. Report missing credentials, destination trouble and overdue backups distinctly. Agree on wording and behavior for existing unencrypted selections before any change.
2. Evaluate a shorter, change-aware interval with a visible maximum age objective. Coalesce bursts, keep a verified full base and measure interference while sending and recording. Any incremental design needs authenticated ordering and deletion records, immutable attachments, dependency verification, periodic full snapshots, rollback and a way to detect a missing link before retiring anything. A readable incremental export does not meet these requirements.
3. Consider a separately protected copy of the random database key for future recovery of a surviving database after device key loss. Bind recovery material to the right database identity and key generation. Rehearse recovery on a separate copy and preserve the original until verification. Account for documents, memory, files, the privacy cost of a second credential and consequences of credential theft or loss. This would have to be provisioned before loss. It cannot repair a database whose only key is already gone. Full independent backups remain necessary for device loss.

## Technical References

1. Android Open Source Project. [File-Based Encryption](https://source.android.com/docs/security/features/encryption/file-based). Credential and device encrypted storage.
2. Android Developers. [Android Keystore System](https://developer.android.com/privacy-and-security/keystore). Key extraction and hardware support.
3. Android Developers. [Define Work Requests](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work). Periodic scheduling and constraints.
4. Zetetic. [SQLCipher Design](https://www.zetetic.net/sqlcipher/design/). Page authentication and initialization.
