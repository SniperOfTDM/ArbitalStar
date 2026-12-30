// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.export

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.sniperoftdm.arbitalstar.BuildConfig
import com.sniperoftdm.arbitalstar.spatial.presets.PresetMotionMode
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * On-device offline 8D audio export worker (Q8 Stage 1).
 *
 * Decodes local audio via Android [MediaExtractor] + [MediaCodec], runs the exact same
 * C++20 DSP library via [NativeOfflineExporter], and writes WAV / FLAC natively or
 * M4A (AAC) via on-device [MediaCodec] + [MediaMuxer] with customizable bitrate and
 * attribution metadata + reproducible sidecar `.json`.
 */
class OfflineExportService(private val context: Context) {

    private val appContext = context.applicationContext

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
        if (NativeOfflineExporter.isAvailable) {
            NativeOfflineExporter.nativeCancel()
        }
    }

    suspend fun exportTrack(
        sourceUri: String,
        sourceFilePath: String,
        config: ExportRenderConfig,
        onProgress: (Float, String) -> Unit
    ): ExportUiState = withContext(Dispatchers.IO) {
        if (!NativeOfflineExporter.isAvailable) {
            return@withContext ExportUiState.Failed("Native audio engine library is not loaded.")
        }

        val startMs = System.currentTimeMillis()
        onProgress(0.02f, "Preparing head model…")
        val kemarFile = ensureKemarAssetExtracted()
            ?: return@withContext ExportUiState.Failed("Built-in MIT KEMAR asset could not be prepared.")

        onProgress(0.06f, "Decoding source audio…")
        val decoded = decodeAudioToFloatPcm(sourceUri, sourceFilePath)
            ?: return@withContext ExportUiState.Failed("Could not decode source audio track.")

        var requestedFormat = config.outputFormat
        var fallbackNotice: String? = null
        if (!isFormatAvailableOnDevice(requestedFormat)) {
            requestedFormat = ExportOutputFormat.WAV_16
            fallbackNotice = "Your phone doesn't support this format — saving WAV."
        }

        val needsAacEncode = (requestedFormat == ExportOutputFormat.M4A)
        val nativeFormat = if (needsAacEncode) ExportOutputFormat.WAV_16 else requestedFormat
        val finalExt = requestedFormat.extension
        val safeBaseName = config.fileName
            .substringBeforeLast('.')
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim()
            .ifBlank { "ArbitalStar_8D" }

        val workDir = File(appContext.cacheDir, "offline_export").apply { mkdirs() }
        val nativeOutFile = File(workDir, "${safeBaseName}_tmp.${nativeFormat.extension}")
        if (nativeOutFile.exists()) nativeOutFile.delete()

        val progressPoller = launch {
            while (isActive) {
                val p = NativeOfflineExporter.nativeGetProgress().coerceIn(0f, 1f)
                val scaled = 0.12f + p * (if (needsAacEncode) 0.70f else 0.82f)
                onProgress(scaled, "Rendering 8D spatial DSP…")
                delay(80L)
            }
        }

        val floatParams = packFloatParams(config)
        val intParams = packIntParams(config, nativeFormat)
        val manualFlat = if (config.motionMode == PresetMotionMode.MANUAL_DRAW && config.manualPathPoints.isNotEmpty()) {
            FloatArray(config.manualPathPoints.size * 3).also { arr ->
                config.manualPathPoints.forEachIndexed { idx, pt ->
                    arr[idx * 3] = pt.tNorm
                    arr[idx * 3 + 1] = pt.azDeg
                    arr[idx * 3 + 2] = pt.elDeg
                }
            }
        } else null

        val nativeResult = try {
            NativeOfflineExporter.nativeRenderToFile(
                pcmInput = decoded.samples,
                srcSampleRate = decoded.sampleRate,
                srcChannels = decoded.channels,
                kemarPath = kemarFile.absolutePath,
                hrtfPackPath = config.hrtfPackPath.orEmpty(),
                outputPath = nativeOutFile.absolutePath,
                presetId = config.preset.id,
                presetName = config.preset.name,
                hrtfPackName = config.hrtfPackName,
                appVersion = BuildConfig.VERSION_NAME.ifBlank { ExportMetadata.DEFAULT_VERSION },
                author = ExportMetadata.DEFAULT_AUTHOR,
                floatParams = floatParams,
                intParams = intParams,
                manualPathFlat = manualFlat
            )
        } finally {
            progressPoller.cancel()
        }

        if (nativeResult == null || nativeResult.size < 6) {
            return@withContext ExportUiState.Failed("Offline spatial render failed.")
        }
        if (nativeResult[0] < 0f) {
            nativeOutFile.delete()
            return@withContext ExportUiState.Failed("Export cancelled.")
        }
        if (nativeResult[0] <= 0f || !nativeOutFile.isFile) {
            return@withContext ExportUiState.Failed("Offline spatial engine returned an error.")
        }

        val finalTempFile: File
        if (needsAacEncode) {
            onProgress(0.84f, "Encoding M4A (${config.bitrateKbps} kbps)…")
            val m4aTemp = File(workDir, "${safeBaseName}_tmp.m4a")
            val encodedOk = encodeWav16ToM4a(
                wav16File = nativeOutFile,
                outM4aFile = m4aTemp,
                sampleRate = config.outputSampleRate,
                bitrateKbps = config.bitrateKbps
            )
            if (encodedOk && m4aTemp.isFile && m4aTemp.length() > 128L) {
                nativeOutFile.delete()
                finalTempFile = m4aTemp
            } else {
                fallbackNotice = "Your phone doesn't support this format — saving WAV."
                requestedFormat = ExportOutputFormat.WAV_16
                finalTempFile = nativeOutFile
            }
        } else {
            finalTempFile = nativeOutFile
        }

        onProgress(0.95f, "Saving to Music/ArbitalStar Exports…")
        val finalFileName = "$safeBaseName.${requestedFormat.extension}"
        val savedInfo = publishToExportsFolder(finalTempFile, finalFileName, requestedFormat.mimeType)
        val sidecarTemp = File(nativeOutFile.absolutePath + ".json")
        if (sidecarTemp.isFile && savedInfo.second != null) {
            runCatching {
                sidecarTemp.copyTo(File(savedInfo.second + ".json"), overwrite = true)
            }
            sidecarTemp.delete()
        }

        val sizeMb = finalTempFile.length() / (1024.0 * 1024.0)
        finalTempFile.delete()
        val elapsedSec = (System.currentTimeMillis() - startMs) / 1000.0
        onProgress(1.0f, "Export complete")

        ExportUiState.Completed(
            outputFilePath = savedInfo.second ?: savedInfo.first,
            displayLocation = savedInfo.first,
            fileSizeMb = sizeMb,
            elapsedSec = elapsedSec,
            measuredLufs = nativeResult[3],
            measuredTruePeakDbtp = nativeResult[4],
            formatFallbackNotice = fallbackNotice
        )
    }

    private fun ensureKemarAssetExtracted(): File? = runCatching {
        val dst = File(appContext.filesDir, "kemar_full.bin")
        if (dst.isFile && dst.length() > 1024L) return dst
        appContext.assets.open("hrtf/kemar_full.bin").use { input ->
            FileOutputStream(dst).use { output -> input.copyTo(output) }
        }
        dst.takeIf { it.isFile && it.length() > 1024L }
    }.getOrNull()

    private data class DecodedPcm(
        val samples: FloatArray,
        val sampleRate: Int,
        val channels: Int
    )

    private fun decodeAudioToFloatPcm(sourceUri: String, sourceFilePath: String): DecodedPcm? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            val file = sourceFilePath.takeIf { it.isNotBlank() }?.let(::File)
            if (file != null && file.isFile && file.canRead()) {
                extractor.setDataSource(file.absolutePath)
            } else {
                extractor.setDataSource(appContext, Uri.parse(sourceUri), null)
            }

            var audioTrackIdx = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIdx = i
                    trackFormat = fmt
                    break
                }
            }
            if (audioTrackIdx < 0 || trackFormat == null) return null
            extractor.selectTrack(audioTrackIdx)

            val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: return null
            var sampleRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
            var pcmEncoding = 2 // AudioFormat.ENCODING_PCM_16BIT

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(trackFormat, null, null, 0)
            codec.start()

            val chunks = ArrayList<FloatArray>()
            var totalSamples = 0
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        val read = extractor.readSampleData(inBuf, 0)
                        if (read < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                            outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)
                        ) {
                            pcmEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val bb = outBuf.slice().order(ByteOrder.LITTLE_ENDIAN)
                            val floats = if (pcmEncoding == 4) { // ENCODING_PCM_FLOAT
                                val count = info.size / 4
                                FloatArray(count) { bb.float }
                            } else {
                                val count = info.size / 2
                                FloatArray(count) { bb.short / 32768f }
                            }
                            chunks.add(floats)
                            totalSamples += floats.size
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            val merged = FloatArray(totalSamples)
            var pos = 0
            for (c in chunks) {
                System.arraycopy(c, 0, merged, pos, c.size)
                pos += c.size
            }
            DecodedPcm(merged, sampleRate, channels)
        } catch (e: Exception) {
            Log.e("OfflineExportService", "Failed decoding source track", e)
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun encodeWav16ToM4a(
        wav16File: File,
        outM4aFile: File,
        sampleRate: Int,
        bitrateKbps: Int
    ): Boolean {
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        return try {
            val rawBytes = wav16File.readBytes()
            // Locate 'data' chunk in WAV
            var dataOffset = 44
            var dataLength = (rawBytes.size - 44).coerceAtLeast(0)
            var scan = 12
            while (scan + 8 <= rawBytes.size) {
                val id = String(rawBytes, scan, 4)
                val size = ByteBuffer.wrap(rawBytes, scan + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
                if (id == "data") {
                    dataOffset = scan + 8
                    dataLength = size.coerceAtMost(rawBytes.size - dataOffset)
                    break
                }
                scan += 8 + size + (size and 1)
            }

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
            var readPos = 0
            var totalFramesFed = 0L
            var inputDone = false
            var outputDone = false

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = encoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = encoder.getInputBuffer(inIdx)!!
                        inBuf.clear()
                        val remaining = dataLength - readPos
                        if (remaining <= 0) {
                            encoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val toCopy = minOf(remaining, inBuf.capacity()) and 3.inv()
                            inBuf.put(rawBytes, dataOffset + readPos, toCopy)
                            val ptsUs = (totalFramesFed * 1_000_000L) / sampleRate
                            encoder.queueInputBuffer(inIdx, 0, toCopy, ptsUs, 0)
                            readPos += toCopy
                            totalFramesFed += (toCopy / 4)
                        }
                    }
                }
                val outIdx = encoder.dequeueOutputBuffer(info, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        muxerTrack = muxer.addTrack(encoder.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                    outIdx >= 0 -> {
                        val outBuf = encoder.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && muxerStarted) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            muxer.writeSampleData(muxerTrack, outBuf, info)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
            true
        } catch (e: Exception) {
            Log.e("OfflineExportService", "M4A encode failed, falling back to WAV", e)
            false
        } finally {
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    /**
     * Publishes rendered file into `Music/ArbitalStar Exports/` (MediaStore on Android 10+ or
     * app-external fallback). Returns `(displayLocation, directFilePathOrNull)`.
     */
    private fun publishToExportsFolder(srcFile: File, fileName: String, mimeType: String): Pair<String, String?> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/ArbitalStar Exports")
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
                val resolver = appContext.contentResolver
                val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(srcFile).use { input -> input.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    val publicDir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                        "ArbitalStar Exports"
                    )
                    return "Music/ArbitalStar Exports/$fileName" to File(publicDir, fileName).absolutePath
                }
            }
        }
        val fallbackDir = File(appContext.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "ArbitalStar Exports")
            .apply { mkdirs() }
        val dst = File(fallbackDir, fileName)
        srcFile.copyTo(dst, overwrite = true)
        return dst.absolutePath to dst.absolutePath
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

    private fun packIntParams(cfg: ExportRenderConfig, nativeFormat: ExportOutputFormat): IntArray = IntArray(34).also { p ->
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
        p[27] = cfg.outputSampleRate
        p[28] = nativeFormat.nativeCode
        p[29] = cfg.bitrateKbps
        p[30] = cfg.trimStartMs
        p[31] = cfg.trimEndMs
        p[32] = cfg.fadeInMs
        p[33] = cfg.fadeOutMs
    }
}
