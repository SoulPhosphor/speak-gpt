package org.teslasoft.assistant.logexport

import android.app.Application
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.CancellationException

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class LogExportDocumentSaveTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val now = Instant.parse("2026-12-01T16:00:00Z")
    private val snapshot = LogExport.Snapshot(now,
        ExportOptions(sources = setOf("event"), allRecords = true, formats = ExportFormat.entries.toSet()),
        listOf(ExportRecord("event", 0, now, "complete diagnostic\n\tat Stack.keep:9\n")),
        mapOf("event" to "Voice Debug Log"), ZoneOffset.UTC, "beta", "fixture")

    @Test fun failedFolderSaveRemovesOnlyItsOwnDocumentsAndKeepsStaging() {
        val provider = provider()
        val existing = provider.createDocument("root", "text/plain", "existing.txt")
        val files = LogExportFiles.create(context, snapshot)
        provider.failName = files.last().name
        try {
            LogExportFiles.save(context, files, DocumentsContract.buildTreeDocumentUri(AUTHORITY, "root"), true)
            fail("Expected write failure")
        } catch (_: IOException) { }
        assertEquals(listOf(existing), provider.directory.listFiles()!!.map { it.name })
        assertTrue(files.all { it.isFile })
    }

    @Test fun cancelledSingleSaveDeletesTheIncompleteNewDocumentAndKeepsStaging() {
        val provider = provider()
        val destination = provider.createDocument("root", "text/plain", "selected.txt")
        val files = LogExportFiles.create(context, snapshot.copy(options = snapshot.options.copy(formats = setOf(ExportFormat.TXT))))
        var calls = 0
        try {
            LogExportFiles.save(context, files, DocumentsContract.buildDocumentUri(AUTHORITY, destination), false) {
                if (++calls == 2) throw CancellationException("cancel")
            }
            fail("Expected cancellation")
        } catch (_: CancellationException) { }
        assertFalse(File(provider.directory, destination).exists())
        assertTrue(files.single().isFile)
    }

    private fun provider(): TestDocuments {
        val provider = TestDocuments()
        provider.directory = File(context.cacheDir, "test_export_provider").apply { deleteRecursively(); mkdirs() }
        provider.attachInfo(context, ProviderInfo().apply {
            authority = AUTHORITY; exported = true; grantUriPermissions = true
            readPermission = "android.permission.MANAGE_DOCUMENTS"
            writePermission = "android.permission.MANAGE_DOCUMENTS"
        })
        ShadowContentResolver.registerProviderInternal(AUTHORITY, provider)
        return provider
    }

    class TestDocuments : DocumentsProvider() {
        lateinit var directory: File
        var failName: String? = null
        override fun onCreate() = true
        override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(arrayOf("root_id"))
        override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor =
            MatrixCursor(arrayOf("document_id"))
        override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor =
            MatrixCursor(arrayOf("document_id")).apply { addRow(arrayOf(documentId)) }
        override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
            check(File(directory, displayName).createNewFile())
            return displayName
        }
        override fun isChildDocument(parentDocumentId: String, documentId: String) =
            parentDocumentId == "root" && File(directory, documentId).exists()
        override fun deleteDocument(documentId: String) { check(File(directory, documentId).delete()) }
        override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
            if (documentId == failName) throw java.io.FileNotFoundException("test storage failure")
            return ParcelFileDescriptor.open(File(directory, documentId), ParcelFileDescriptor.parseMode(mode))
        }
    }
    companion object { private const val AUTHORITY = "test.log.export.documents" }
}
