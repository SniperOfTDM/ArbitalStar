// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.extractors

import androidx.compose.runtime.Immutable
import com.sniperoftdm.arbitalstar.app.DemoTrackGenerator
import com.sniperoftdm.arbitalstar.app.TrackOverridesStore
import com.sniperoftdm.arbitalstar.library.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Immutable
data class LyricLine(
    val id: Int,
    val timestampMs: Long,
    val endTimestampMs: Long,
    val text: String,
    val isInterlude: Boolean = false
)

@Immutable
data class TrackLyrics(
    val lines: List<LyricLine>,
    val isSynced: Boolean,
    val offsetMs: Long = 0L
)

/**
 * Loads local sidecar `.lrc` / `.txt` lyrics beside an audio file (or saved overrides) and parses
 * standard `[mm:ss.xx]` timestamps, `[offset:...]` tags, and instrumental/blank interludes.
 */
object LyricsExtractor {

    private val LRC_TAG_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val OFFSET_TAG_REGEX = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
    private val METADATA_TAG_REGEX = Regex("""^\[[a-zA-Z]+:.*]$""")

    private const val INTRO_INTERLUDE_THRESHOLD_MS = 3_500L
    private const val GAP_INTERLUDE_THRESHOLD_MS = 7_500L
    private const val PREV_LINE_HOLD_MS = 3_600L
    private const val MAX_LRC_CHARS = 256 * 1024

    suspend fun loadForTrack(
        track: Track,
        overridesStore: TrackOverridesStore? = null
    ): TrackLyrics? = withContext(Dispatchers.IO) {
        if (overridesStore?.isLyricsCleared(track.id) == true) {
            return@withContext null
        }
        overridesStore?.getCustomLyricsRaw(track.id)?.let { raw ->
            parseLrc(raw)?.let { return@withContext it }
        }

        if (track.id == DemoTrackGenerator.DEMO_TRACK_1_ID) {
            return@withContext demoOrbitalLyrics()
        }
        if (track.id == DemoTrackGenerator.DEMO_TRACK_2_ID) {
            return@withContext demoBinauralLyrics()
        }

        if (track.filePath.isBlank()) return@withContext null
        val audioFile = File(track.filePath)
        val basePath = audioFile.absolutePath.substringBeforeLast('.')

        val lrcFile = File("$basePath.lrc")
        if (lrcFile.isFile && lrcFile.canRead()) {
            val content = runCatching { lrcFile.readText(Charsets.UTF_8) }.getOrNull()
            if (!content.isNullOrBlank()) {
                return@withContext parseLrc(content)
            }
        }

        val txtFile = File("$basePath.txt")
        if (txtFile.isFile && txtFile.canRead()) {
            val content = runCatching { txtFile.readText(Charsets.UTF_8) }.getOrNull()
            if (!content.isNullOrBlank()) {
                val plain = content.lineSequence()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .mapIndexed { idx, text -> LyricLine(idx, 0L, 0L, text, isInterlude = false) }
                    .toList()
                if (plain.isNotEmpty()) {
                    return@withContext TrackLyrics(lines = plain, isSynced = false)
                }
            }
        }

        null
    }

    fun loadRawTextForTrack(
        track: Track,
        overridesStore: TrackOverridesStore? = null
    ): String {
        if (overridesStore?.isLyricsCleared(track.id) == true) return ""
        overridesStore?.getCustomLyricsRaw(track.id)?.let { return it }
        if (track.filePath.isNotBlank()) {
            val base = File(track.filePath).absolutePath.substringBeforeLast('.')
            val lrc = File("$base.lrc")
            if (lrc.isFile && lrc.canRead()) {
                runCatching { lrc.readText(Charsets.UTF_8) }.getOrNull()?.let { return it }
            }
            val txt = File("$base.txt")
            if (txt.isFile && txt.canRead()) {
                runCatching { txt.readText(Charsets.UTF_8) }.getOrNull()?.let { return it }
            }
        }
        return ""
    }

    fun isSyncedLrcFormat(text: String): Boolean {
        return LRC_TAG_REGEX.containsMatchIn(text)
    }

    private data class RawEntry(
        val timestampMs: Long,
        val text: String,
        val isBlankBreak: Boolean
    )

    fun parseLrc(raw: String): TrackLyrics? {
        if (raw.isBlank()) return null
        val boundedRaw = if (raw.length > MAX_LRC_CHARS) raw.substring(0, MAX_LRC_CHARS) else raw
        var offsetMs = 0L
        val rawEntries = mutableListOf<RawEntry>()

        boundedRaw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return@forEach

            OFFSET_TAG_REGEX.find(trimmed)?.let { m ->
                offsetMs = (m.groupValues[1].toLongOrNull() ?: 0L).coerceIn(-60_000L, 60_000L)
                return@forEach
            }

            val matches = LRC_TAG_REGEX.findAll(trimmed).toList()
            if (matches.isEmpty()) return@forEach

            val lyricText = trimmed.replace(LRC_TAG_REGEX, "").trim()
            val isExplicitBlank = lyricText.isEmpty() ||
                lyricText == "..." ||
                lyricText == "…" ||
                lyricText == "♪" ||
                lyricText == "🎵"

            matches.forEach { m ->
                val min = m.groupValues[1].toLongOrNull() ?: return@forEach
                val sec = m.groupValues[2].toLongOrNull() ?: return@forEach
                if (sec >= 60L) return@forEach
                val fracRaw = m.groupValues[3]
                val ms = when (fracRaw.length) {
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    3 -> fracRaw.toLongOrNull() ?: 0L
                    else -> 0L
                }
                val ts = min * 60_000L + sec * 1_000L + ms
                rawEntries.add(
                    RawEntry(
                        timestampMs = ts,
                        text = if (isExplicitBlank) "" else lyricText,
                        isBlankBreak = isExplicitBlank
                    )
                )
            }
        }

        if (rawEntries.isNotEmpty()) {
            val sorted = rawEntries.sortedBy { it.timestampMs }
            val built = mutableListOf<LyricLine>()
            var nextId = 0

            // Intro instrumental interlude if the first vocal line begins well after 0:00
            val first = sorted.first()
            if (!first.isBlankBreak && first.timestampMs >= INTRO_INTERLUDE_THRESHOLD_MS) {
                built.add(
                    LyricLine(
                        id = nextId++,
                        timestampMs = 0L,
                        endTimestampMs = first.timestampMs,
                        text = "",
                        isInterlude = true
                    )
                )
            }

            for (i in sorted.indices) {
                val cur = sorted[i]
                val next = sorted.getOrNull(i + 1)

                // Collapse consecutive blank entries into a single interlude
                if (cur.isBlankBreak) {
                    if (built.lastOrNull()?.isInterlude == true) continue
                    val endMs = next?.timestampMs ?: (cur.timestampMs + 4_000L)
                    if (endMs - cur.timestampMs >= 1_200L) {
                        built.add(
                            LyricLine(
                                id = nextId++,
                                timestampMs = cur.timestampMs,
                                endTimestampMs = endMs,
                                text = "",
                                isInterlude = true
                            )
                        )
                    }
                    continue
                }

                val nextTs = next?.timestampMs
                if (nextTs != null && !next.isBlankBreak && (nextTs - cur.timestampMs) >= GAP_INTERLUDE_THRESHOLD_MS) {
                    // Long instrumental break between two vocal lines -> end line cleanly and roll 3 dots
                    val interludeStart = cur.timestampMs + PREV_LINE_HOLD_MS
                    built.add(
                        LyricLine(
                            id = nextId++,
                            timestampMs = cur.timestampMs,
                            endTimestampMs = interludeStart,
                            text = cur.text,
                            isInterlude = false
                        )
                    )
                    built.add(
                        LyricLine(
                            id = nextId++,
                            timestampMs = interludeStart,
                            endTimestampMs = nextTs,
                            text = "",
                            isInterlude = true
                        )
                    )
                } else {
                    val endMs = (nextTs ?: (cur.timestampMs + 5_000L)).coerceAtLeast(cur.timestampMs + 500L)
                    built.add(
                        LyricLine(
                            id = nextId++,
                            timestampMs = cur.timestampMs,
                            endTimestampMs = endMs,
                            text = cur.text,
                            isInterlude = false
                        )
                    )
                }
            }

            if (built.isNotEmpty()) {
                return TrackLyrics(lines = built, isSynced = true, offsetMs = offsetMs)
            }
        }

        val plain = boundedRaw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !METADATA_TAG_REGEX.matches(it) }
            .mapIndexed { idx, text -> LyricLine(idx, 0L, 0L, text, isInterlude = false) }
            .toList()
        return if (plain.isNotEmpty()) TrackLyrics(lines = plain, isSynced = false) else null
    }

    fun activeLineIndex(lyrics: TrackLyrics, positionMs: Long): Int {
        if (!lyrics.isSynced || lyrics.lines.isEmpty()) return -1
        val adjustedPos = positionMs + lyrics.offsetMs + 120L
        val lines = lyrics.lines
        var lo = 0
        var hi = lines.lastIndex
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timestampMs <= adjustedPos) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }

    private fun demoOrbitalLyrics(): TrackLyrics = parseLrc(
        """
        [00:00.00] ArbitalStar · Real-Time KEMAR HRTF
        [00:03.00] Warm stereo pads drifting in orbit
        [00:06.00] Switch to 8D Audio to drag sound 360°
        [00:09.00] Crisp arpeggios reveal binaural ITD
        [00:12.00] Try Gyro Lock to anchor audio in space
        [00:15.00] Rotate your phone · feel the stage stay fixed
        [00:18.00] Tap any lyric line to seek instantaneously
        [00:21.00] Zero-jitter C++20 Oboe audio pipeline
        """.trimIndent()
    )!!

    private fun demoBinauralLyrics(): TrackLyrics = parseLrc(
        """
        [00:00.00] Binaural Pulse · Acoustic Localization
        [00:04.00] High-frequency woodblock transients
        [00:08.00] Hear front vs. behind pinna cues
        [00:12.00] Watch the live L/R ear ILD meters
        [00:16.00] Hold Stereo A/B to hear raw vs. 8D
        """.trimIndent()
    )!!
}
