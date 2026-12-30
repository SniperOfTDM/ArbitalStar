// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.extractors

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.sniperoftdm.arbitalstar.app.TrackTagOverride
import com.sniperoftdm.arbitalstar.library.model.Track
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.Charset

sealed interface TagWriteResult {
    data class FileUpdated(val message: String) : TagWriteResult
    data class ReadOnlyOrDenied(val errorMessage: String) : TagWriteResult
}

/**
 * Corruption-safe audio tag writer for Android:
 * - Detects read-only folders, unmounted/restricted SD cards, and non-writable files upfront so the
 *   original file is never touched and a clear error is returned.
 * - For writable MP3 files, writes a valid ID3v2.3 tag (preserving APIC cover art and unknown frames)
 *   to a sibling `.tagtmp` file, fsyncs, verifies payload integrity, and swaps atomically.
 * - Updates Android MediaStore and triggers MediaScanner so other music apps see the new tags.
 */
object AudioTagWriter {

    private val UTF16_LE: Charset = Charset.forName("UTF-16LE")
    private val REPLACED_FRAME_IDS = setOf("TIT2", "TALB", "TPE1", "TPE2", "TCOM", "TPE3", "TPUB")

    fun writeTags(
        context: Context,
        track: Track,
        override: TrackTagOverride
    ): TagWriteResult {
        val filePath = track.filePath.trim()
        val file = if (filePath.isNotBlank()) File(filePath) else null

        if (file != null) {
            if (!file.exists() || !file.isFile) {
                return TagWriteResult.ReadOnlyOrDenied(
                    "File not found on storage (may have been moved or removed); original untouched."
                )
            }
            val parent = file.parentFile
            val isRemovableSd = isLikelyRemovableSdCard(file)
            if (!file.canWrite() || parent == null || !parent.canWrite()) {
                val place = if (isRemovableSd) "SD card" else "read-only folder"
                return TagWriteResult.ReadOnlyOrDenied(
                    "Cannot edit tags on $place (read-only storage). Original file left untouched."
                )
            }

            if (file.extension.equals("mp3", ignoreCase = true)) {
                val writeErr = writeId3v23Atomically(file, override)
                if (writeErr != null) {
                    return TagWriteResult.ReadOnlyOrDenied(writeErr)
                }
                updateMediaStoreBestEffort(context, track, override)
                runCatching {
                    MediaScannerConnection.scanFile(
                        context.applicationContext,
                        arrayOf(file.absolutePath),
                        null,
                        null
                    )
                }
                return TagWriteResult.FileUpdated("Tags written to file & synced with MediaStore")
            }
        }

        // Non-MP3 formats (FLAC/M4A/OGG/WAV): update MediaStore metadata if permitted without risking container corruption
        val updatedRows = updateMediaStoreStrict(context, track, override)
        return when {
            updatedRows > 0 -> {
                if (file != null) {
                    runCatching {
                        MediaScannerConnection.scanFile(
                            context.applicationContext,
                            arrayOf(file.absolutePath),
                            null,
                            null
                        )
                    }
                }
                TagWriteResult.FileUpdated("Tags updated in MediaStore")
            }
            updatedRows == -1 -> TagWriteResult.ReadOnlyOrDenied(
                "Storage permission denied (read-only folder or SD card). Original file left untouched."
            )
            else -> TagWriteResult.ReadOnlyOrDenied(
                "Could not write tags to this file format or read-only folder. Original file left untouched."
            )
        }
    }

    private fun isLikelyRemovableSdCard(file: File): Boolean {
        val path = file.absolutePath
        if (path.startsWith("/storage/emulated/")) return false
        if (path.startsWith("/storage/") && !path.startsWith("/storage/self/")) return true
        return runCatching { Environment.isExternalStorageRemovable(file) }.getOrDefault(false)
    }

    private fun updateMediaStoreBestEffort(context: Context, track: Track, override: TrackTagOverride) {
        runCatching { updateMediaStoreStrict(context, track, override) }
    }

    /** Returns updated row count, 0 if not updated, or -1 on SecurityException / read-only denial. */
    private fun updateMediaStoreStrict(context: Context, track: Track, override: TrackTagOverride): Int {
        if (!track.contentUri.startsWith("content://")) return 0
        val values = ContentValues().apply {
            override.title?.takeIf { it.isNotBlank() }?.let { put(MediaStore.Audio.Media.TITLE, it) }
            override.artist?.takeIf { it.isNotBlank() }?.let { put(MediaStore.Audio.Media.ARTIST, it) }
            override.album?.takeIf { it.isNotBlank() }?.let { put(MediaStore.Audio.Media.ALBUM, it) }
            override.composer?.takeIf { it.isNotBlank() }?.let { put(MediaStore.Audio.Media.COMPOSER, it) }
        }
        if (values.size() == 0) return 0
        return try {
            context.contentResolver.update(Uri.parse(track.contentUri), values, null, null)
        } catch (_: SecurityException) {
            -1
        } catch (_: Throwable) {
            0
        }
    }

    /**
     * Atomically replaces or prepends an ID3v2.3 header on an MP3 file while preserving all
     * non-text frames (e.g. embedded APIC cover art) and the entire MPEG audio payload byte-for-byte.
     * Returns null on success or a human-readable error message with the original file untouched.
     */
    private fun writeId3v23Atomically(file: File, override: TrackTagOverride): String? {
        val parent = file.parentFile ?: return "Parent folder is unavailable; original file untouched."
        if (parent.usableSpace < file.length() + 512L * 1024L) {
            return "Not enough free storage to rewrite tags safely; original file untouched."
        }

        val tmpFile = File(parent, ".${file.name}.tagtmp")
        val backupFile = File(parent, ".${file.name}.tagbak")
        try {
            if (tmpFile.exists()) tmpFile.delete()
            if (backupFile.exists()) backupFile.delete()

            val preservedFrames = ByteArrayOutputStream()
            var audioPayloadOffset = 0L

            FileInputStream(file).use { fis ->
                val header = ByteArray(10)
                val read = fis.read(header)
                if (read == 10 &&
                    header[0] == 'I'.code.toByte() &&
                    header[1] == 'D'.code.toByte() &&
                    header[2] == '3'.code.toByte()
                ) {
                    val majorVersion = header[3].toInt() and 0xFF
                    val tagSize = decodeSynchsafe(header[6], header[7], header[8], header[9])
                    if (tagSize >= 0 && 10L + tagSize <= file.length()) {
                        audioPayloadOffset = 10L + tagSize
                        // Preserve existing non-replaced frames (like APIC cover art) for ID3v2.3 tags
                        if (majorVersion == 3 && tagSize <= 16 * 1024 * 1024) {
                            val existingBody = ByteArray(tagSize)
                            var got = 0
                            while (got < tagSize) {
                                val n = fis.read(existingBody, got, tagSize - got)
                                if (n <= 0) break
                                got += n
                            }
                            if (got == tagSize) {
                                copyPreservedV23Frames(existingBody, preservedFrames)
                            }
                        }
                    }
                }
            }

            val newFrames = ByteArrayOutputStream()
            override.title?.takeIf { it.isNotBlank() }?.let { writeTextFrame(newFrames, "TIT2", it) }
            override.album?.takeIf { it.isNotBlank() }?.let { writeTextFrame(newFrames, "TALB", it) }
            override.artist?.takeIf { it.isNotBlank() }?.let { writeTextFrame(newFrames, "TPE1", it) }
            override.albumArtist?.takeIf { it.isNotBlank() }?.let { writeTextFrame(newFrames, "TPE2", it) }
            override.composer?.takeIf { it.isNotBlank() }?.let { writeTextFrame(newFrames, "TCOM", it) }
            override.conductor?.takeIf { it.isNotBlank() }?.let { writeTextFrame(newFrames, "TPE3", it) }
            override.publisher?.takeIf { it.isNotBlank() }?.let { writeTextFrame(newFrames, "TPUB", it) }
            newFrames.write(preservedFrames.toByteArray())

            val bodyBytes = newFrames.toByteArray()
            val expectedPayloadBytes = file.length() - audioPayloadOffset

            FileOutputStream(tmpFile).use { out ->
                // ID3v2.3 header: "ID3", v2.3.0, flags=0, synchsafe size
                out.write(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0))
                out.write(encodeSynchsafe(bodyBytes.size))
                out.write(bodyBytes)

                FileInputStream(file).use { fis ->
                    var toSkip = audioPayloadOffset
                    while (toSkip > 0L) {
                        val skipped = fis.skip(toSkip)
                        if (skipped <= 0L) break
                        toSkip -= skipped
                    }
                    val buf = ByteArray(32 * 1024)
                    var copied = 0L
                    while (true) {
                        val n = fis.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        copied += n
                    }
                    if (copied != expectedPayloadBytes) {
                        throw IllegalStateException("Audio payload copy mismatch ($copied != $expectedPayloadBytes)")
                    }
                }
                out.flush()
                runCatching { out.fd.sync() }
            }

            if (tmpFile.length() != 10L + bodyBytes.size + expectedPayloadBytes) {
                tmpFile.delete()
                return "Tag verification failed; original file left untouched."
            }

            // Safe atomic swap with rollback if rename fails
            if (!file.renameTo(backupFile)) {
                tmpFile.delete()
                return "Could not lock file for writing (read-only storage); original file untouched."
            }
            if (!tmpFile.renameTo(file)) {
                backupFile.renameTo(file)
                tmpFile.delete()
                return "Could not commit updated tags; original file restored untouched."
            }
            backupFile.delete()
            return null
        } catch (e: SecurityException) {
            runCatching { tmpFile.delete() }
            if (!file.exists() && backupFile.exists()) runCatching { backupFile.renameTo(file) }
            return "Read-only folder or SD card denied tag write. Original file left untouched."
        } catch (e: Exception) {
            runCatching { tmpFile.delete() }
            if (!file.exists() && backupFile.exists()) runCatching { backupFile.renameTo(file) }
            return "Failed to save tags (${e.message ?: "I/O error"}). Original file left untouched."
        }
    }

    private fun copyPreservedV23Frames(body: ByteArray, out: ByteArrayOutputStream) {
        var pos = 0
        while (pos + 10 <= body.size) {
            if (body[pos] == 0.toByte()) break // padding
            val id = String(body, pos, 4, Charsets.ISO_8859_1)
            if (!id.all { it in 'A'..'Z' || it in '0'..'9' }) break
            val frameSize = ((body[pos + 4].toInt() and 0xFF) shl 24) or
                ((body[pos + 5].toInt() and 0xFF) shl 16) or
                ((body[pos + 6].toInt() and 0xFF) shl 8) or
                (body[pos + 7].toInt() and 0xFF)
            if (frameSize <= 0 || pos + 10 + frameSize > body.size) break
            if (id !in REPLACED_FRAME_IDS) {
                out.write(body, pos, 10 + frameSize)
            }
            pos += 10 + frameSize
        }
    }

    private fun writeTextFrame(out: ByteArrayOutputStream, frameId: String, text: String) {
        val textBytes = text.toByteArray(UTF16_LE)
        val payloadSize = 1 + 2 + textBytes.size // encoding(0x01) + BOM(FF FE) + UTF-16LE
        out.write(frameId.toByteArray(Charsets.ISO_8859_1))
        out.write(
            byteArrayOf(
                ((payloadSize ushr 24) and 0xFF).toByte(),
                ((payloadSize ushr 16) and 0xFF).toByte(),
                ((payloadSize ushr 8) and 0xFF).toByte(),
                (payloadSize and 0xFF).toByte(),
                0,
                0
            )
        )
        out.write(0x01) // UTF-16 with BOM
        out.write(0xFF)
        out.write(0xFE)
        out.write(textBytes)
    }

    private fun decodeSynchsafe(b0: Byte, b1: Byte, b2: Byte, b3: Byte): Int {
        return ((b0.toInt() and 0x7F) shl 21) or
            ((b1.toInt() and 0x7F) shl 14) or
            ((b2.toInt() and 0x7F) shl 7) or
            (b3.toInt() and 0x7F)
    }

    private fun encodeSynchsafe(value: Int): ByteArray = byteArrayOf(
        ((value ushr 21) and 0x7F).toByte(),
        ((value ushr 14) and 0x7F).toByte(),
        ((value ushr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte()
    )
}
