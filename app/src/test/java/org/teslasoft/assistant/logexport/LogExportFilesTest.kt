package org.teslasoft.assistant.logexport

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.shadows.ShadowContentResolver
import org.teslasoft.assistant.R
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.CancellationException

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class LogExportFilesTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private fun snapshot() = LogExport.Snapshot(Instant.parse("2026-12-01T16:00:00Z"),
        ExportOptions(sources = setOf("event"), allRecords = true, formats = ExportFormat.entries.toSet()),
        listOf(ExportRecord("event", 0, Instant.parse("2026-12-01T15:59:00Z"), "whole message\nstack trace\n")),
        mapOf("event" to "Voice Debug Log"), ZoneOffset.UTC, "beta", "test")

    @Test fun bothFilesUseTheSameBaseAndFailureOrCancellationDoesNotLeavePartialExports() {
        val first = LogExportFiles.create(app, snapshot())
        assertEquals(2, first.size)
        assertEquals(first[0].nameWithoutExtension, first[1].nameWithoutExtension)
        first.forEach { assertTrue(it.readText().contains("stack trace")) }
        val parent = first.first().parentFile!!.parentFile!!
        val before = parent.listFiles()!!.map { it.name }.toSet()
        var calls = 0
        try {
            LogExportFiles.create(app, snapshot()) { if (++calls >= 3) throw CancellationException() }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) { }
        assertEquals(before, parent.listFiles()!!.map { it.name }.toSet())
        assertTrue(first.all { it.isFile }) // A later failed export never removes an earlier share.
        val badCache = File(app.cacheDir, "not-a-directory").apply { writeText("block") }
        val badContext = object : ContextWrapper(app) { override fun getCacheDir() = badCache }
        assertThrows(Exception::class.java) { LogExportFiles.create(badContext, snapshot()) }
    }

    @Test fun singleDocumentSaveWritesWholeFileAndFailureOrCancellationPropagates() {
        val destination = File(app.cacheDir, "saved.txt")
        val provider = object : ContentProvider() {
            override fun onCreate() = true
            override fun getType(uri: Uri) = "text/plain"
            override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
            override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
                if (uri.lastPathSegment == "refused") throw IOException("fixture storage failure")
                return ParcelFileDescriptor.open(destination, ParcelFileDescriptor.MODE_CREATE or
                    ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_TRUNCATE)
            }
        }
        provider.attachInfo(app, ProviderInfo().apply { authority = "export.test" })
        ShadowContentResolver.registerProviderInternal("export.test", provider)
        val file = LogExportFiles.create(app, snapshot()).first()
        LogExportFiles.save(app, listOf(file), Uri.parse("content://export.test/document/saved"), false)
        assertEquals(file.readText(), destination.readText())
        assertThrows(Exception::class.java) {
            LogExportFiles.save(app, listOf(file), Uri.parse("content://export.test/document/refused"), false)
        }
        assertThrows(CancellationException::class.java) {
            LogExportFiles.save(app, listOf(file), Uri.parse("content://export.test/document/saved"), false) {
                throw CancellationException()
            }
        }
    }

    @Test fun multiFileShareUsesReadOnlyGrantsAndRetainsItsStagedFiles() {
        val provider = FileProvider()
        val info = ProviderInfo().apply {
            authority = "${app.packageName}.fileprovider"; exported = false; grantUriPermissions = true
            name = FileProvider::class.java.name; packageName = app.packageName; applicationInfo = app.applicationInfo
            metaData = android.os.Bundle().apply { putInt("android.support.FILE_PROVIDER_PATHS", R.xml.file_paths) }
        }
        org.robolectric.Shadows.shadowOf(app.packageManager).addOrUpdateProvider(info)
        provider.attachInfo(app, info)
        ShadowContentResolver.registerProviderInternal("${app.packageName}.fileprovider", provider)
        val files = LogExportFiles.create(app, snapshot())
        val intent = LogExportFiles.share(app, files)
        assertEquals(android.content.Intent.ACTION_SEND_MULTIPLE, intent.action)
        assertEquals(2, intent.clipData!!.itemCount)
        assertEquals(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
            intent.flags and (android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
        assertEquals(listOf("text/plain", "application/json"), intent.getStringArrayExtra(android.content.Intent.EXTRA_MIME_TYPES)!!.toList())
        assertTrue(files.all { it.isFile })
    }
}
