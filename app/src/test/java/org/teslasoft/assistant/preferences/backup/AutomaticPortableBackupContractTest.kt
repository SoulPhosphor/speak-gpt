package org.teslasoft.assistant.preferences.backup

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomaticPortableBackupContractTest {

    @Test
    fun automaticPathUsesPortableWriterAndNeverRawSnapshotWriter() {
        val controller = source("preferences/backup/AutoBackupController.kt")
        assertTrue(controller.contains("AutomaticPortableBackupWriter.create"))
        assertFalse(controller.contains("RecoveryBackupManager.createBackup"))
    }

    @Test
    fun automaticWriterUsesPortablePackageAndDoesNotRotateOrDeleteOldBackups() {
        val writer = source("preferences/backup/AutomaticPortableBackupWriter.kt")
        assertTrue(writer.contains("PortableRecoveryWriter.createPackage"))
        assertTrue(writer.contains("RecoveryFileNaming.automaticRecoveryPackage"))
        assertTrue(writer.contains("RecoveryDocumentPublication.incompleteName"))
        assertTrue(writer.contains("RecoveryDocumentPublication.finalize"))
        assertFalse(writer.contains("rotate("))
        assertFalse(writer.contains("listFiles"))
    }

    @Test fun aScreenOffReadbackIsStillPartOfTheHandsFreeConversation() {
        assertTrue(AutoBackupController.deferAutomaticBackup(false, true, false))
        assertTrue(AutoBackupController.deferAutomaticBackup(true, false, false))
        assertTrue(AutoBackupController.deferAutomaticBackup(false, false, true))
        assertFalse(AutoBackupController.deferAutomaticBackup(false, false, false))
    }

    @Test fun allAutomaticTriggersWaitForIdleAndStartupOnlySchedules() {
        val startup = source("app/MainApplication.kt")
        assertFalse(startup.contains("AutoBackupController.runIfDue("))
        assertTrue(startup.contains("AutoBackupScheduling.queueOverdue(this)"))
        val schedule = source("preferences/backup/AutoBackupScheduling.kt")
        assertTrue(schedule.contains("setRequiresDeviceIdle(true)"))
        assertFalse(schedule.contains(".setBackoffCriteria("))
        val requests = schedule.split("WorkRequestBuilder<AutoBackupWorker>").drop(1)
        assertTrue(requests.isNotEmpty())
        requests.forEach { assertTrue(it.substringBefore(".build()").contains(".setConstraints(idle())")) }
        val controller = source("preferences/backup/AutoBackupController.kt")
        assertTrue(controller.contains("if (requireDue && busy(appContext))"))
        assertTrue(controller.contains("WhisperActivity.shared.whisperActive"))
        assertTrue(controller.contains("run(context, requireDue = false)"))
    }

    private fun source(relative: String): String {
        val candidates = listOf(
            File("src/main/java/org/teslasoft/assistant/$relative"),
            File("app/src/main/java/org/teslasoft/assistant/$relative"),
            File(System.getProperty("user.dir"), "src/main/java/org/teslasoft/assistant/$relative"),
            File(System.getProperty("user.dir"), "app/src/main/java/org/teslasoft/assistant/$relative")
        )
        return candidates.firstOrNull { it.isFile }?.readText()
            ?: error("Missing production source: $relative")
    }
}
