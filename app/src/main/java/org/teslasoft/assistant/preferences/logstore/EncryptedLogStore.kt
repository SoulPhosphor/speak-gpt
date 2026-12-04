/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.preferences.logstore

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.security.SecureRandom
import java.time.LocalDateTime
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** How many entries a log keeps and for how long. [maxEntries] of [Int.MAX_VALUE] keeps every entry. */
data class LogRetention(val maxEntries: Int, val maxAgeDays: Long) {
    /** A log's file is rewritten once it holds more records than this: its limit plus a quarter. */
    val compactAbove: Int
        get() = if (maxEntries == Int.MAX_VALUE) Int.MAX_VALUE
        else (maxEntries.toLong() + maxOf(1L, (maxEntries.toLong() + 3L) / 4L)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    /** A log's file is also rewritten once its oldest entry is this many days older than its newest: the day limit plus a quarter. */
    val compactAfterDays: Long
        get() = maxAgeDays + maxOf(1L, (maxAgeDays + 3L) / 4L)
}

/** The log entry rules the store applies without knowing the entry format. */
interface LogEntryFormat {
    /** The entries of [text] kept under [retention] as of [now], whole and in order. */
    fun keep(text: String, retention: LogRetention, now: LocalDateTime): List<String>

    /** The time of the newest entry in [text] that has a readable time, or null. */
    fun newestTime(text: String): LocalDateTime?

    /** Every entry of [text], whole and in order; joined they give [text] back. */
    fun entries(text: String): List<String>
}

/**
 * The diagnostic logs on disk: one file per log, each entry encrypted on its
 * own with AES-256-GCM and framed with its length, so adding a line encrypts
 * only that line and appends it to that log's file. Nothing else is read or
 * rewritten for an ordinary line.
 *
 * Trimming is done in batches: once a log's file holds more records than its
 * limit plus a quarter, or its oldest entry is older than its day limit plus a
 * quarter, it is rewritten once with the entries the limits keep.
 * Reading applies the log's limits as of its newest entry, so what is shown
 * and exported is what trimming the whole log on every write used to leave.
 *
 * A record that was cut short when the app died is not read and is removed
 * before the next append; a record that cannot be decrypted is skipped and
 * the rest of the log stays readable. When the key cannot be read, every log
 * reads as unavailable and nothing is written until it can be read; a key
 * that can never be read again is replaced only after [quarantineAll] moved
 * the logs aside ([LogKeyRecovery]).
 *
 * File: the 4-byte [MAGIC], then records of a 4-byte big-endian length, a
 * 12-byte nonce and the ciphertext with its 16-byte tag. The log's name is
 * authenticated with each record, so a record cannot pass as another log's.
 *
 * Safe for use from any thread; one lock covers every log of the store.
 */
class EncryptedLogStore(
    private val dir: File,
    private val format: LogEntryFormat,
    private val key: () -> SecretKey?,
    private val random: SecureRandom = SecureRandom(),
    private val now: () -> LocalDateTime = { LocalDateTime.now() }
) {
    private val lock = Any()
    /** Whole records in each log's file, learned once per process from the file itself. */
    private val records = HashMap<String, Int>()
    /** The end of each log's last whole record, when bytes after it remain from an interrupted write. */
    private val tornAt = HashMap<String, Long>()
    /** The time of each log's oldest entry that has one (null: none), learned once from the file. */
    private val oldest = HashMap<String, LocalDateTime?>()

    private fun file(log: String) = File(dir, "$log$EXTENSION")

    /** Adds [text] as one entry; true when it was written. [durable] waits until it is on disk. */
    fun append(log: String, text: String, retention: LogRetention, durable: Boolean = false): Boolean = synchronized(lock) {
        val secret = key() ?: return false
        val target = file(log)
        val count = recordCount(log, target) ?: return false
        tornAt.remove(log)?.let { end -> RandomAccessFile(target, "rw").use { it.setLength(end) } }
        val frame = frame(secret, log, text)
        dir.mkdirs()
        FileOutputStream(target, true).use { out ->
            if (target.length() == 0L) out.write(MAGIC)
            out.write(frame)
            out.flush()
            if (durable) out.fd.sync()
        }
        records[log] = count + 1
        if (count + 1 > retention.compactAbove || pastDayLimit(log, text, retention, secret)) compact(log, retention, secret)
        true
    }

    /** The log's kept text, or null when it cannot be read now. "" when it has no entries. */
    fun read(log: String, retention: LogRetention): String? = synchronized(lock) {
        val secret = key() ?: return null
        val all = readAll(log, secret) ?: return null
        if (all.isEmpty()) return ""
        val text = all.joinToString("")
        format.keep(text, retention, format.newestTime(text) ?: now()).joinToString("")
    }

    /**
     * Rewrites the log as [change] makes it from the log's kept text; for the
     * rare writer that must drop older entries of its own. True when written.
     */
    fun rewrite(log: String, retention: LogRetention, change: (String) -> String): Boolean = synchronized(lock) {
        val secret = key() ?: return false
        val all = readAll(log, secret) ?: return false
        val text = all.joinToString("")
        val kept = format.keep(text, retention, format.newestTime(text) ?: now()).joinToString("")
        val changed = change(kept)
        replace(log, secret, format.entries(changed))
    }

    /** Removes every entry of the log; true when it is empty afterwards. */
    fun clear(log: String): Boolean = synchronized(lock) {
        val target = file(log)
        val cleared = !target.exists() || target.delete()
        if (cleared) { records[log] = 0; tornAt.remove(log); oldest.remove(log) }
        cleared
    }

    /**
     * Places [entries] before the log's current entries in one step, for moving
     * a log stored elsewhere into this store. The written file replaces the old
     * one only once it is complete, so an interruption leaves the log as it was.
     */
    internal fun prepend(log: String, entries: List<String>): Boolean = synchronized(lock) {
        val secret = key() ?: return false
        val current = readAll(log, secret) ?: return false
        replace(log, secret, entries + current)
    }

    /** Every readable record of the log as written, untrimmed; null when it cannot be read now. */
    internal fun entries(log: String): List<String>? = synchronized(lock) {
        val secret = key() ?: return null
        readAll(log, secret)
    }

    /** Whether any log has a file; for telling a first use from a lost key. */
    internal fun hasLogFiles(): Boolean = synchronized(lock) { logFiles().isNotEmpty() }

    /**
     * Moves every log file, unchanged, into a new folder under [QUARANTINE],
     * for a key that can never be read again: nothing is deleted. True when no
     * log file is left in place.
     */
    internal fun quarantineAll(stamp: String): Boolean = synchronized(lock) {
        val files = logFiles()
        if (files.isNotEmpty()) {
            val target = File(File(dir, QUARANTINE), stamp)
            if (!target.mkdirs() && !target.isDirectory) return false
            files.forEach { it.renameTo(File(target, it.name)) }
        }
        records.clear(); tornAt.clear(); oldest.clear()
        logFiles().isEmpty()
    }

    private fun logFiles(): List<File> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(EXTENSION) }?.toList().orEmpty()

    /** Whether the log's oldest entry is older than its day limit plus a quarter, as of the entry just added. */
    private fun pastDayLimit(log: String, added: String, retention: LogRetention, secret: SecretKey): Boolean {
        val newest = format.newestTime(added) ?: return false
        val first = if (oldest.containsKey(log)) oldest[log] else firstTime(log, secret).also { oldest[log] = it }
        return first != null && first.isBefore(newest.minusDays(retention.compactAfterDays))
    }

    /** The time of the first readable entry that has one; read once, then kept in [oldest]. */
    private fun firstTime(log: String, secret: SecretKey): LocalDateTime? {
        val target = file(log)
        if (!target.exists()) return null
        DataInputStream(target.inputStream().buffered()).use { input ->
            if (!hasMagic(input)) return null
            while (true) {
                val length = try { input.readInt() } catch (_: EOFException) { return null }
                if (length < NONCE_BYTES + TAG_BYTES || length > MAX_RECORD_BYTES) return null
                val body = ByteArray(length)
                try { input.readFully(body) } catch (_: EOFException) { return null }
                open(secret, log, body)?.let(format::newestTime)?.let { return it }
            }
        }
    }

    private fun compact(log: String, retention: LogRetention, secret: SecretKey) {
        val all = readAll(log, secret) ?: return
        replace(log, secret, format.keep(all.joinToString(""), retention, now()))
    }

    private fun replace(log: String, secret: SecretKey, entries: List<String>): Boolean {
        dir.mkdirs()
        val target = file(log)
        val temp = File(dir, "$log$EXTENSION$TEMP")
        FileOutputStream(temp).use { out ->
            out.write(MAGIC)
            for (entry in entries) out.write(frame(secret, log, entry))
            out.flush()
            out.fd.sync()
        }
        if (!temp.renameTo(target)) { temp.delete(); return false }
        records[log] = entries.size
        tornAt.remove(log)
        oldest.remove(log)
        return true
    }

    /** Every readable record's text, in order; null when the file is not a log file. */
    private fun readAll(log: String, secret: SecretKey): List<String>? {
        val target = file(log)
        if (!target.exists() || target.length() == 0L) { records[log] = 0; return emptyList() }
        val out = ArrayList<String>()
        var whole = 0
        var end = MAGIC.size.toLong()
        DataInputStream(target.inputStream().buffered()).use { input ->
            if (!hasMagic(input)) return null
            while (true) {
                val length = try { input.readInt() } catch (_: EOFException) { break }
                if (length < NONCE_BYTES + TAG_BYTES || length > MAX_RECORD_BYTES) break
                val body = ByteArray(length)
                try { input.readFully(body) } catch (_: EOFException) { break }
                whole++
                end += 4L + length
                open(secret, log, body)?.let(out::add)
            }
        }
        records[log] = whole
        if (end < target.length()) tornAt[log] = end else tornAt.remove(log)
        return out
    }

    /** The number of whole records, from their lengths alone; null when the file is not a log file. */
    private fun recordCount(log: String, target: File): Int? {
        records[log]?.let { return it }
        if (!target.exists() || target.length() == 0L) { records[log] = 0; return 0 }
        var whole = 0
        var end = MAGIC.size.toLong()
        RandomAccessFile(target, "r").use { raf ->
            val head = ByteArray(MAGIC.size)
            if (raf.length() < MAGIC.size) return null
            raf.readFully(head)
            if (!head.contentEquals(MAGIC)) return null
            while (end + 4L <= raf.length()) {
                raf.seek(end)
                val length = raf.readInt()
                if (length < NONCE_BYTES + TAG_BYTES || length > MAX_RECORD_BYTES) break
                if (end + 4L + length > raf.length()) break
                whole++
                end += 4L + length
            }
            if (end < raf.length()) tornAt[log] = end else tornAt.remove(log)
        }
        records[log] = whole
        return whole
    }

    private fun hasMagic(input: DataInputStream): Boolean {
        val head = ByteArray(MAGIC.size)
        return try { input.readFully(head); head.contentEquals(MAGIC) } catch (_: EOFException) { false }
    }

    private fun frame(secret: SecretKey, log: String, text: String): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secret, GCMParameterSpec(TAG_BYTES * 8, nonce))
        cipher.updateAAD(log.toByteArray(Charsets.UTF_8))
        val sealed = cipher.doFinal(text.toByteArray(Charsets.UTF_8))
        val length = NONCE_BYTES + sealed.size
        return ByteArrayOutputStream(4 + length).apply {
            write(length ushr 24); write(length ushr 16); write(length ushr 8); write(length)
            write(nonce); write(sealed)
        }.toByteArray()
    }

    private fun open(secret: SecretKey, log: String, body: ByteArray): String? = try {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(TAG_BYTES * 8, body, 0, NONCE_BYTES))
        cipher.updateAAD(log.toByteArray(Charsets.UTF_8))
        String(cipher.doFinal(body, NONCE_BYTES, body.size - NONCE_BYTES), Charsets.UTF_8)
    } catch (_: Exception) {
        null
    }

    companion object {
        internal val MAGIC = byteArrayOf('L'.code.toByte(), 'O'.code.toByte(), 'G'.code.toByte(), 1)
        internal const val EXTENSION = ".log"
        internal const val QUARANTINE = "quarantine"
        private const val TEMP = ".tmp"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val NONCE_BYTES = 12
        private const val TAG_BYTES = 16
        /** Larger than any entry the app writes; a length beyond it marks a damaged record. */
        private const val MAX_RECORD_BYTES = 64 * 1024 * 1024
    }
}
