/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.preferences.backup

import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** File primitives used at the direct-database crash boundary. */
internal object DurableRecoveryFileOps {
    fun writeAtomic(target: File, bytes: ByteArray): Boolean {
        val parent = target.parentFile ?: return false
        if (!ensureDirectoryDurable(parent)) return false
        val temporary = File(parent, target.name + ".writing")
        return try {
            writeAndSync(temporary, bytes)
            if (!atomicReplace(temporary, target)) return false
            target.readBytes().contentEquals(bytes)
        } catch (_: Exception) {
            runCatching { temporary.delete() }
            false
        }
    }

    fun copyAndSync(source: File, target: File): Boolean {
        val parent = target.parentFile ?: return false
        if (!source.isFile || !ensureDirectoryDurable(parent)) return false
        return try {
            source.inputStream().buffered().use { input ->
                FileOutputStream(target).buffered().use { output ->
                    input.copyTo(output)
                    output.flush()
                }
            }
            syncFile(target) && syncDirectory(parent)
        } catch (_: Exception) {
            false
        }
    }

    fun atomicReplace(staged: File, target: File): Boolean {
        if (staged.parentFile?.canonicalFile != target.parentFile?.canonicalFile) return false
        return try {
            Files.move(
                staged.toPath(), target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING
            )
            syncDirectory(target.parentFile ?: return false)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun deleteAndSync(file: File): Boolean {
        if (!file.exists()) return true
        val parent = file.parentFile ?: return false
        return try {
            if (!file.delete()) false else syncDirectory(parent)
        } catch (_: Exception) {
            false
        }
    }

    fun deleteEmptyDirectoryAndSync(directory: File): Boolean {
        if (!directory.exists()) return true
        val parent = directory.parentFile ?: return false
        return try {
            directory.isDirectory && directory.delete() && syncDirectory(parent)
        } catch (_: Exception) {
            false
        }
    }

    fun syncFile(file: File): Boolean = try {
        FileOutputStream(file, true).use {
            it.flush()
            it.fd.sync()
        }
        true
    } catch (_: Exception) {
        false
    }

    private fun writeAndSync(file: File, bytes: ByteArray) {
        FileOutputStream(file).use { output ->
            output.write(bytes)
            output.flush()
            output.fd.sync()
        }
    }

    private fun ensureDirectoryDurable(directory: File): Boolean {
        if (directory.exists()) return directory.isDirectory
        val parent = directory.parentFile ?: return false
        if (!ensureDirectoryDurable(parent)) return false
        return try {
            (directory.mkdir() || directory.isDirectory) && syncDirectory(parent)
        } catch (_: Exception) {
            false
        }
    }

    /** Flush the owning directory, the per-category root and its parent.
     * The attachment directories are created by the existing storage helpers. */
    fun syncAttachmentPath(file: File): Boolean {
        val owner = file.parentFile ?: return false
        val root = owner.parentFile ?: return false
        val parent = root.parentFile ?: return false
        return syncDirectory(owner) && syncDirectory(root) && syncDirectory(parent)
    }

    fun syncDirectory(directory: File): Boolean {
        if (!directory.isDirectory) return false
        val descriptor = try {
            Os.open(directory.path, OsConstants.O_RDONLY, 0)
        } catch (_: Exception) {
            null
        }
        // Host Android implementations can expose regular files through Os
        // but require NIO to open directories. Both paths force metadata.
        return try {
            if (descriptor != null) {
                try { Os.fsync(descriptor) } finally { Os.close(descriptor) }
            } else {
                FileChannel.open(directory.toPath(), StandardOpenOption.READ).use { it.force(true) }
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}
