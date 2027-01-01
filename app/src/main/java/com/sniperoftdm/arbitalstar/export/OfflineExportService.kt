// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.export

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import com.sniperoftdm.arbitalstar.BuildConfig
import com.sniperoftdm.arbitalstar.spatial.presets.PresetMotionMode
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * On-device offline 8D audio export worker (Q8 / v1.7.1 hardened).
 *
 * - Decodes directly in C++ via NDK `AMediaExtractor` + `AMediaCodec` from a file descriptor
 *   (`0` bytes of JVM heap used for PCM audio — eliminates OutOfMemoryError crashes and 6% stalls).
 * - Runs the exact same C++20 DSP chain as live playback via [NativeOfflineExporter].
 * - Writes WAV / FLAC natively in C++, or streams WAV16 -> M4A (AAC) in 16 KB chunks via
 *   [MediaCodec] + [MediaMuxer] with customizable bitrate and MediaStore `content://` publishing.
 */
class OfflineExportService(private val context: Context) {

    private val appContext = context.applicationContext
    private val localCancelFlag = AtomicBoolean(false)

    private data class PublishedExport(
        val displayLocation: String,
        val contentUri: String?,
        val directFilePath: String?
    )

    fun isFormatAvailableOnDevice(format: ExportOutputFormat): Boolean = when (format) {
        ExportOutputFormat.WAV_16,
        ExportOutputFormat.WAV_24,
        ExportOutputFormat.WAV_32F,
        ExportOutputFormat.FLAC_16,
        ExportOutputFormat.FLAC_24 -> true
        ExportOutputFormat.M4A -> hasEncoderForMime("audio/mp4a-latm")
        ExportOutputFormat.MP3 -> hasEncoderForMime("audio/mpeg")
    }

    private fun hasEncoderForMime(mime: String): Boolean = runCatching {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        list.codecInfos.any { info ->
            info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
        }
    }.getOrDefault(false)

    fun cancelActiveExport() {
        localCancelFlag.set(true)
        if (NativeOfflineExporter.isAvailable) {
            runCatching { NativeOfflineExporter.nativeCancel() }
        }
    }

    suspend fun exportTrack(
        sourceUri: String,
        sourceFilePath: String,
        config: ExportRenderConfig,
        onProgress: (Float, String) -> Unit
    ): ExportUiState = withContext(Dispatchers.IO) {
        localCancelFlag.set(false)
        if (!NativeOfflineExporter.isAvailable) {
            return@withContext ExportUiState.Failed("Native 8D audio engine library is not loaded.")
        }

        val workDir = File(appContext.cacheDir, "offline_export").apply { mkdirs() }
        var nativeOutFile: File? = null
        var m4aTempFile: File? = null

        try {
            val startMs = System.currentTimeMillis()
            onProgress(0.02f, "Preparing head model…")
            val kemarFile = ensureKemarAssetExtracted()
                ?: return@withContext ExportUiState.Failed("Built-in MIT KEMAR head model could not be prepared.")

            var requestedFormat = config.outputFormat
            var fallbackNotice: String? = null
            if (!isFormatAvailableOnDevice(requestedFormat)) {
                requestedFormat = ExportOutputFormat.WAV_16
                fallbackNotice = "Your phone doesn't support this format — saving WAV."
            }

            val needsAacEncode = (requestedFormat == ExportOutputFormat.M4A)
            val effectiveSampleRate = if (needsAacEncode && config.outputSampleRate > 48000) {
                fallbackNotice = fallbackNotice ?: "M4A (AAC) supports up to 48 kHz — rendered at 48 kHz."
                48000
            } else {
                config.outputSampleRate
            }
            val nativeFormat = if (needsAacEncode) ExportOutputFormat.WAV_16 else requestedFormat
            val safeBaseName = config.fileName
                .substringBeforeLast('.')
                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                .trim()
                .ifBlank { "ArbitalStar_8D" }

            val outTmp = File(workDir, "${safeBaseName}_${System.currentTimeMillis()}_tmp.${nativeFormat.extension}")
            nativeOutFile = outTmp
            if (outTmp.exists()) outTmp.delete()

            val floatParams = packFloatParams(config)
            val intParams = packIntParams(config, nativeFormat, effectiveSampleRate)
            val manualFlat = if (config.motionMode == PresetMotionMode.MANUAL_DRAW && config.manualPathPoints.isNotEmpty()) {
                FloatArray(config.manualPathPoints.size * 3).also { arr ->
                    config.manualPathPoints.forEachIndexed { idx, pt ->
                        arr[idx * 3] = pt.tNorm
                        arr[idx * 3 + 1] = pt.azDeg
                        arr[idx * 3 + 2] = pt.elDeg
                    }
                }
            } else null

            val progressScale = if (needsAacEncode) 0.82f else 0.94f
            val progressPoller = launch {
                while (isActive && !localCancelFlag.get()) {
                    val rawP = NativeOfflineExporter.nativeGetProgress().coerceIn(0f, 1f)
                    val phase = NativeOfflineExporter.nativeGetPhase()
                    val label = when (phase) {
                        1 -> "Decoding source audio…"
                        2 -> "Rendering 8D spatial audio…"
                        3 -> "Writing audio file…"
                        else -> "Preparing 8D engine…"
                    }
                    onProgress((rawP * progressScale).coerceIn(0.02f, progressScale), label)
                    delay(60L)
                }
            }

            onProgress(0.03f, "Opening source audio…")
            val nativeResult: FloatArray? = try {
                runNativeRenderFromSource(
                    sourceUri = sourceUri,
                    sourceFilePath = sourceFilePath,
                    kemarPath = kemarFile.absolutePath,
                    outputPath = outTmp.absolutePath,
                    config = config,
                    floatParams = floatParams,
                    intParams = intParams,
                    manualFlat = manualFlat
                )
            } finally {
                progressPoller.cancel()
            }

            if (localCancelFlag.get()) {
                return@withContext ExportUiState.Failed("Export cancelled.")
            }

            val nativeErr = runCatching { NativeOfflineExporter.nativeGetLastError() }.getOrNull().orEmpty().trim()
            if (nativeResult == null || nativeResult.size < 6) {
                return@withContext ExportUiState.Failed(
                    nativeErr.ifBlank { "Offline 8D render could not complete. Try trimming the track or choosing WAV 16-bit." }
                )
            }
            if (nativeResult[0] < 0f) {
                return@withContext ExportUiState.Failed("Export cancelled.")
            }
            if (nativeResult[0] <= 0f || !outTmp.isFile || outTmp.length() <= 44L) {
                return@withContext ExportUiState.Failed(
                    nativeErr.ifBlank { "Offline spatial engine could not render this track." }
                )
            }

            val finalTempFile: File
            if (needsAacEncode) {
                onProgress(0.83f, "Encoding M4A (${config.bitrateKbps} kbps)…")
                val m4aTmp = File(workDir, "${safeBaseName}_${System.currentTimeMillis()}_tmp.m4a")
                m4aTempFile = m4aTmp
                val encodedOk = encodeWav16ToM4aStreaming(
                    wav16File = outTmp,
                    outM4aFile = m4aTmp,
                    sampleRate = effectiveSampleRate,
                    bitrateKbps = config.bitrateKbps,
                    onEncodeProgress = { frac ->
                        onProgress(0.83f + 0.11f * frac.coerceIn(0f, 1f), "Encoding M4A (${config.bitrateKbps} kbps)…")
                    }
                )
                if (localCancelFlag.get()) {
                    return@withContext ExportUiState.Failed("Export cancelled.")
                }
                if (encodedOk && m4aTmp.isFile && m4aTmp.length() > 128L) {
                    outTmp.delete()
                    finalTempFile = m4aTmp
                } else {
                    m4aTmp.delete()
                    fallbackNotice = "Your phone's AAC encoder declined this track — saved lossless WAV instead."
                    requestedFormat = ExportOutputFormat.WAV_16
                    finalTempFile = outTmp
                }
            } else {
                finalTempFile = outTmp
            }

            onProgress(0.95f, "Saving to Music/ArbitalStar Exports…")
            val finalFileName = "$safeBaseName.${requestedFormat.extension}"
            val published = publishToExportsFolder(finalTempFile, finalFileName, requestedFormat)
                ?: return@withContext ExportUiState.Failed("Could not save file to device storage. Check free storage space.")

            val sidecarTemp = File(outTmp.absolutePath + ".json")
            if (sidecarTemp.isFile) {
                if (published.directFilePath != null) {
                    runCatching {
                        val sidecarDst = File(published.directFilePath + ".json")
                        sidecarDst.parentFile?.mkdirs()
                        sidecarTemp.copyTo(sidecarDst, overwrite = true)
                    }
                }
                sidecarTemp.delete()
            }

            val sizeMb = finalTempFile.length() / (1024.0 * 1024.0)
            finalTempFile.delete()
            val elapsedSec = (System.currentTimeMillis() - startMs) / 1000.0
            onProgress(1.0f, "Export complete")

            ExportUiState.Completed(
                outputFilePath = published.directFilePath ?: published.displayLocation,
                displayLocation = published.displayLocation,
                fileSizeMb = sizeMb,
                elapsedSec = elapsedSec,
                measuredLufs = nativeResult[3],
                measuredTruePeakDbtp = nativeResult[4],
                formatFallbackNotice = fallbackNotice,
                contentUri = published.contentUri,
                mimeType = requestedFormat.mimeType
            )
        } catch (ce: CancellationException) {
            cancelActiveExport()
            throw ce
        } catch (oom: OutOfMemoryError) {
            Log.e("OfflineExportService", "Out of memory during export", oom)
            ExportUiState.Failed("Not enough free memory to export this track. Close background apps or trim the track range in Custom Render.")
        } catch (t: Throwable) {
            Log.e("OfflineExportService", "Unexpected export failure", t)
            ExportUiState.Failed(t.message?.takeIf { it.isNotBlank() } ?: "Export failed unexpectedly. Please try again.")
        } finally {
            runCatching {
                nativeOutFile?.let { f ->
                    if (f.exists()) f.delete()
                    File(f.absolutePath + ".json").takeIf { it.exists() }?.delete()
                }
                m4aTempFile?.takeIf { it.exists() }?.delete()
            }
        }
    }

    private fun runNativeRenderFromSource(
        sourceUri: String,
        sourceFilePath: String,
        kemarPath: String,
        outputPath: String,
        config: ExportRenderConfig,
        floatParams: FloatArray,
        intParams: IntArray,
        manualFlat: FloatArray?
    ): FloatArray? {
        val version = BuildConfig.VERSION_NAME.ifBlank { ExportMetadata.DEFAULT_VERSION }
        val directFile = sourceFilePath.takeIf { it.isNotBlank() }?.let(::File)
        if (directFile != null && directFile.isFile && directFile.canRead()) {
            ParcelFileDescriptor.open(directFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                return NativeOfflineExporter.nativeRenderFromFd(
                    fd = pfd.fd,
                    offset = 0L,
                    length = directFile.length(),
                    kemarPath = kemarPath,
                    hrtfPackPath = config.hrtfPackPath.orEmpty(),
                    outputPath = outputPath,
                    presetId = config.preset.id,
                    presetName = config.preset.name,
                    hrtfPackName = config.hrtfPackName,
                    appVersion = version,
                    author = ExportMetadata.DEFAULT_AUTHOR,
                    floatParams = floatParams,
                    intParams = intParams,
                    manualPathFlat = manualFlat
                )
            }
        }

        val parsedUri = Uri.parse(sourceUri)
        val afd = appContext.contentResolver.openAssetFileDescriptor(parsedUri, "r")
        if (afd != null) {
            afd.use { descriptor ->
                return NativeOfflineExporter.nativeRenderFromFd(
                    fd = descriptor.parcelFileDescriptor.fd,
                    offset = descriptor.startOffset,
                    length = descriptor.declaredLength,
                    kemarPath = kemarPath,
                    hrtfPackPath = config.hrtfPackPath.orEmpty(),
                    outputPath = outputPath,
                    presetId = config.preset.id,
                    presetName = config.preset.name,
                    hrtfPackName = config.hrtfPackName,
                    appVersion = version,
                    author = ExportMetadata.DEFAULT_AUTHOR,
                    floatParams = floatParams,
                    intParams = intParams,
                    manualPathFlat = manualFlat
                )
            }
        }

        // Last-resort URI open via openFileDescriptor
        appContext.contentResolver.openFileDescriptor(parsedUri, "r")?.use { pfd ->
            return NativeOfflineExporter.nativeRenderFromFd(
                fd = pfd.fd,
                offset = 0L,
                length = pfd.statSize,
                kemarPath = kemarPath,
                hrtfPackPath = config.hrtfPackPath.orEmpty(),
                outputPath = outputPath,
                presetId = config.preset.id,
                presetName = config.preset.name,
                hrtfPackName = config.hrtfPackName,
                appVersion = version,
                author = ExportMetadata.DEFAULT_AUTHOR,
                floatParams = floatParams,
                intParams = intParams,
                manualPathFlat = manualFlat
            )
        }
        return null
    }

    private fun ensureKemarAssetExtracted(): File? = runCatching {
        val dst = File(appContext.filesDir, "kemar_full.bin")
        if (dst.isFile && dst.length() > 1024L) return dst
        appContext.assets.open("hrtf/kemar_full.bin").use { input ->
            FileOutputStream(dst).use { output -> input.copyTo(output) }
        }
        dst.takeIf { it.isFile && it.length() > 1024L }
    }.getOrNull()

    /**
     * Streams WAV16 PCM into Android AAC MediaCodec + MediaMuxer using a tiny 16 KB buffer
     * (zero full-file ByteArray allocation — eliminates OOM crashes on long tracks).
     */
    private fun encodeWav16ToM4aStreaming(
        wav16File: File,
        outM4aFile: File,
        sampleRate: Int,
        bitrateKbps: Int,
        onEncodeProgress: (Float) -> Unit
    ): Boolean {
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var raf: RandomAccessFile? = null
        return try {
            raf = RandomAccessFile(wav16File, "r")
            val fileLen = raf.length()
            if (fileLen <= 44L) return false

            // Scan WAV chunks safely without loading PCM into RAM
            var dataOffset = 44L
            var dataLength = (fileLen - 44L).coerceAtLeast(0L)
            raf.seek(12L)
            val hdr = ByteArray(8)
            while (raf.filePointer + 8L <= fileLen) {
                if (raf.read(hdr) != 8) break
                val id = String(hdr, 0, 4, Charsets.US_ASCII)
                val chunkSize = ByteBuffer.wrap(hdr, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                if (id == "data") {
                    dataOffset = raf.filePointer
                    dataLength = chunkSize.coerceAtMost((fileLen - dataOffset).coerceAtLeast(0L))
                    break
                }
                val nextPos = raf.filePointer + chunkSize + (chunkSize and 1L)
                if (nextPos <= raf.filePointer || nextPos > fileLen) break
                raf.seek(nextPos)
            }
            if (dataLength <= 0L) return false
            raf.seek(dataOffset)

            val fmt = MediaFormat.createAudioFormat("audio/mp4a-latm", sampleRate, 2).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrateKbps.coerceIn(64, 512) * 1000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32768)
            }
            encoder = MediaCodec.createEncoderByType("audio/mp4a-latm")
            encoder.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()

            muxer = MediaMuxer(outM4aFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var muxerTrack = -1
            var muxerStarted = false

            val info = MediaCodec.BufferInfo()
            val chunkBuf = ByteArray(16 * 1024)
            var bytesReadTotal = 0L
            var totalFramesFed = 0L
            var inputDone = false
            var outputDone = false
            var postEosNoOutputCount = 0
            var lastReportedPct = -1

            while (!outputDone) {
                if (localCancelFlag.get()) return false

                if (!inputDone) {
                    val inIdx = encoder.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = encoder.getInputBuffer(inIdx)!!
                        inBuf.clear()
                        val remaining = dataLength - bytesReadTotal
                        if (remaining <= 0L) {
                            encoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val maxChunk = minOf(remaining, inBuf.capacity().toLong(), chunkBuf.size.toLong()).toInt() and 3.inv()
                            if (maxChunk <= 0) {
                                encoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                val actuallyRead = raf.read(chunkBuf, 0, maxChunk)
                                if (actuallyRead <= 0) {
                                    encoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    inputDone = true
                                } else {
                                    val aligned = actuallyRead and 3.inv()
                                    if (aligned > 0) {
                                        inBuf.put(chunkBuf, 0, aligned)
                                        val ptsUs = (totalFramesFed * 1_000_000L) / sampleRate
                                        encoder.queueInputBuffer(inIdx, 0, aligned, ptsUs, 0)
                                        bytesReadTotal += aligned
                                        totalFramesFed += (aligned / 4)
                                        val pct = ((bytesReadTotal * 100L) / dataLength).toInt()
                                        if (pct != lastReportedPct) {
                                            lastReportedPct = pct
                                            onEncodeProgress(bytesReadTotal.toFloat() / dataLength.toFloat())
                                        }
                                    } else {
                                        encoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                        inputDone = true
                                    }
                                }
                            }
                        }
                    }
                }

                val outIdx = encoder.dequeueOutputBuffer(info, 5_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            muxerTrack = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    outIdx >= 0 -> {
                        postEosNoOutputCount = 0
                        val outBuf = encoder.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0 &&
                            (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && muxerStarted
                        ) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            muxer.writeSampleData(muxerTrack, outBuf, info)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (inputDone && ++postEosNoOutputCount >= 120) {
                            outputDone = true
                        }
                    }
                }
            }
            muxerStarted
        } catch (t: Throwable) {
            Log.e("OfflineExportService", "Streaming M4A encode failed, falling back to WAV", t)
            false
        } finally {
            runCatching { raf?.close() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    /**
     * Publishes rendered file into `Music/ArbitalStar Exports/` via MediaStore on Android 10+,
     * with fallback to `Downloads/ArbitalStar Exports/` and app-external Music directory.
     * Returns a [PublishedExport] containing the real MediaStore `content://` URI so Play & Share
     * work cleanly under Scoped Storage without `FileUriExposedException`.
     */
    private fun publishToExportsFolder(
        srcFile: File,
        fileName: String,
        format: ExportOutputFormat
    ): PublishedExport? {
        val mediaStoreMime = when (format) {
            ExportOutputFormat.WAV_16,
            ExportOutputFormat.WAV_24,
            ExportOutputFormat.WAV_32F -> "audio/x-wav"
            else -> format.mimeType
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // 1. Primary: Music/ArbitalStar Exports via MediaStore.Audio
            insertIntoMediaStore(
                collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                relativeDir = "${Environment.DIRECTORY_MUSIC}/ArbitalStar Exports",
                fileName = fileName,
                mimeType = mediaStoreMime,
                srcFile = srcFile,
                displayPrefix = "Music/ArbitalStar Exports",
                publicBaseDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            )?.let { return it }

            // 2. Secondary: Downloads/ArbitalStar Exports (in case OEM ROM rejects a MIME in Audio table)
            insertIntoMediaStore(
                collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                relativeDir = "${Environment.DIRECTORY_DOWNLOADS}/ArbitalStar Exports",
                fileName = fileName,
                mimeType = mediaStoreMime,
                srcFile = srcFile,
                displayPrefix = "Downloads/ArbitalStar Exports",
                publicBaseDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            )?.let { return it }
        }

        // 3. Fallback: app-specific external Music directory
        return runCatching {
            val fallbackDir = File(appContext.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "ArbitalStar Exports")
                .apply { mkdirs() }
            val dst = File(fallbackDir, fileName)
            srcFile.copyTo(dst, overwrite = true)
            PublishedExport(
                displayLocation = "App Music/ArbitalStar Exports/$fileName",
                contentUri = null,
                directFilePath = dst.absolutePath
            )
        }.onFailure {
            Log.e("OfflineExportService", "All storage publish paths failed", it)
        }.getOrNull()
    }

    private fun insertIntoMediaStore(
        collection: Uri,
        relativeDir: String,
        fileName: String,
        mimeType: String,
        srcFile: File,
        displayPrefix: String,
        publicBaseDir: File
    ): PublishedExport? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val resolver = appContext.contentResolver
        var insertedUri: Uri? = null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            insertedUri = resolver.insert(collection, values) ?: return null
            val outStream = resolver.openOutputStream(insertedUri)
                ?: throw IllegalStateException("Could not open MediaStore output stream")
            outStream.use { out ->
                FileInputStream(srcFile).use { input ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                    }
                    out.flush()
                }
            }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(insertedUri, values, null, null)

            val publicDir = File(publicBaseDir, "ArbitalStar Exports")
            PublishedExport(
                displayLocation = "$displayPrefix/$fileName",
                contentUri = insertedUri.toString(),
                directFilePath = File(publicDir, fileName).absolutePath
            )
        } catch (t: Throwable) {
            Log.w("OfflineExportService", "MediaStore publish failed for $relativeDir: ${t.message}")
            insertedUri?.let { runCatching { resolver.delete(it, null, null) } }
            null
        }
    }

    private fun packFloatParams(cfg: ExportRenderConfig): FloatArray = FloatArray(32).also { f ->
        f[0] = 0f // initialAzimuthDeg
        f[1] = 0f // initialElevationDeg
        f[2] = 1.5f // initialDistanceM
        f[3] = cfg.stereoSpreadDeg
        f[4] = cfg.earProfile.pinnaScale
        f[5] = cfg.rt60Seconds
        f[6] = cfg.roomSizeMeters
        f[7] = cfg.mixTimeMs
        f[8] = cfg.wallDampingLow
        f[9] = cfg.wallDampingMid
        f[10] = cfg.wallDampingHigh
        f[11] = cfg.dryWetRatio
        f[12] = cfg.airAbsorption
        f[13] = 0f // listenerOffsetX
        f[14] = 1.0f // distanceRolloffExp
        f[15] = cfg.audioBalance
        f[16] = cfg.effectiveTargetLufs
        f[17] = cfg.motionSpeedDegPerSec
        f[18] = cfg.heightSway.amplitudeDeg
        f[19] = cfg.manualPathDurationSec
        f[20] = cfg.playbackSpeed
        f[21] = cfg.pitchSemitones
        f[22] = when (cfg.roomTailMode) {
            ExportRoomTailMode.AUTO_3X_RT60 -> -1f
            ExportRoomTailMode.FIXED_SECONDS -> cfg.roomTailFixedSec
            ExportRoomTailMode.NONE -> 0f
        }
        for (b in 0 until 5) {
            f[23 + b] = cfg.eqBandGainsDb.getOrElse(b) { 0f }
        }
    }

    private fun packIntParams(
        cfg: ExportRenderConfig,
        nativeFormat: ExportOutputFormat,
        effectiveSampleRate: Int
    ): IntArray = IntArray(34).also { p ->
        p[0] = if (cfg.spatializerEnabled) 1 else 0
        p[1] = if (cfg.enhancedElevationEnabled) 1 else 0
        p[2] = if (cfg.bassAnchorEnabled) 1 else 0
        p[3] = if (cfg.limiterEnabled) 1 else 0
        p[4] = if (cfg.roomEnabled) 1 else 0
        p[5] = if (!cfg.roomEnabled) 0 else if (cfg.rt60Seconds >= 1.6f) 2 else 1
        p[6] = if (cfg.earlyReflectionHrtf) 1 else 0
        p[7] = if (cfg.cleanModeMinPhase) 1 else 0
        p[8] = if (cfg.smoothDirectionMagItd) 1 else 0
        p[9] = if (cfg.nearFieldEnabled) 1 else 0
        p[10] = if (cfg.elevationNotchEnabled) 1 else 0
        p[11] = if (cfg.elevationEqEnabled) 1 else 0
        p[12] = if (cfg.frontBackEqEnabled) 1 else 0
        p[13] = 0 // physicalDistanceRolloff
        p[14] = if (cfg.dopplerEnabled) 1 else 0
        p[15] = if (cfg.flatCalibrationDfEq) 1 else 0
        p[16] = if (cfg.eqEnabled) 1 else 0
        p[17] = if (cfg.dynamicLoudnessEnabled) 1 else 0
        p[18] = if (cfg.dynamicEqEnabled) 1 else 0
        p[19] = if (cfg.effectiveLufsEnabled) 1 else 0
        p[20] = if (cfg.limiterEnabled) 1 else 0
        p[21] = cfg.motionMode.ordinal
        p[22] = if (cfg.motionCounterClockwise) 1 else 0
        p[23] = if (cfg.manualPathLoop) 1 else 0
        p[24] = if (cfg.pitchLockedWsola) 1 else 0
        p[25] = if (cfg.formantPreserve) 1 else 0
        p[26] = if (cfg.monoTo3dEnabled) 1 else 0
        p[27] = effectiveSampleRate
        p[28] = nativeFormat.nativeCode
        p[29] = cfg.bitrateKbps
        p[30] = cfg.trimStartMs
        p[31] = cfg.trimEndMs
        p[32] = cfg.fadeInMs
        p[33] = cfg.fadeOutMs
    }
}
