package org.teslasoft.assistant.logexport

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

/** App-private staging plus native document-provider saves and scoped, read-only sharing. */
object LogExportFiles {
    private const val DIRECTORY = "log_exports"
    private const val KEEP_MILLIS = 7 * 24 * 60 * 60 * 1000L

    fun create(context: Context, snapshot: LogExport.Snapshot, checkCancelled: () -> Unit = {}): List<File> {
        val parent = File(context.cacheDir, DIRECTORY).apply { check(mkdirs() || isDirectory) }
        // No immediate post-share deletion: receivers can consume grants asynchronously.
        parent.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > KEEP_MILLIS }
            ?.forEach { it.deleteRecursively() }
        val run = File(parent, UUID.randomUUID().toString()).apply { check(mkdir()) }
        val stamp = DateTimeFormatter.ofPattern("uuuu-MM-dd_HH-mm-ss_SSS'Z'")
            .withZone(ZoneOffset.UTC).format(snapshot.reference)
        return try {
            snapshot.options.formats.sortedBy { it.ordinal }.map { format ->
                checkCancelled()
                File(run, "SpeakGPT_Logs_$stamp.${format.extension}").also { file ->
                    file.bufferedWriter(Charsets.UTF_8).use { writer ->
                        LogExport.write(snapshot, format, object : java.io.Writer() {
                            override fun write(c: CharArray, off: Int, len: Int) { checkCancelled(); writer.write(c, off, len) }
                            override fun flush() = writer.flush()
                            override fun close() = Unit
                        })
                    }
                }
            }
        } catch (e: Exception) { run.deleteRecursively(); throw e }
    }

    fun share(context: Context, files: List<File>): Intent {
        require(files.isNotEmpty() && files.all { it.isFile })
        val uris = files.map { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it) }
        return Intent(if (files.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
            type = if (files.size == 1) mime(files.single()) else "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, files.map(::mime).toTypedArray())
            if (uris.size == 1) putExtra(Intent.EXTRA_STREAM, uris.single())
            else putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            clipData = ClipData.newUri(context.contentResolver, "Export Logs", uris.first()).apply {
                uris.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun mime(file: File) = ExportFormat.entries.first { it.extension == file.extension }.mime

    fun save(context: Context, files: List<File>, destination: Uri, folder: Boolean, checkCancelled: () -> Unit = {}) {
        // ACTION_CREATE_DOCUMENT also supplies a new document owned by this save.
        val created = mutableListOf<Uri>().apply { if (!folder) add(destination) }
        try {
            require(files.isNotEmpty() && files.all { it.isFile })
            val parent = if (folder) DocumentsContract.buildDocumentUriUsingTree(destination,
                DocumentsContract.getTreeDocumentId(destination)) else null
            files.forEach { file ->
                checkCancelled()
                val uri = if (parent != null) DocumentsContract.createDocument(context.contentResolver,
                    parent, mime(file), file.name)?.also { created += it }
                    ?: throw IOException("Document not created") else destination
                val stream = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Document not writable")
                stream.use { out -> file.inputStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        checkCancelled()
                        val size = input.read(buffer)
                        if (size < 0) break
                        out.write(buffer, 0, size)
                    }
                } }
            }
        } catch (e: Exception) {
            // Remove only documents this operation created, never existing folder contents.
            created.forEach { runCatching { DocumentsContract.deleteDocument(context.contentResolver, it) } }
            throw e
        }
    }
}
