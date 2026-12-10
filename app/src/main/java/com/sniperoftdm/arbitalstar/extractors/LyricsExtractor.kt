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
    val timestampMs: Long,
    val text: String
)

@Immutable
data class TrackLyrics(
    val lines: List<LyricLine>,
    val isSynced: Boolean
)

/**
 * Loads local sidecar `.lrc` / `.txt` lyrics beside an audio file and parses standard
 * `[mm:ss.xx]` timestamps, with built-in synced showcase lyrics for the 8D demo tracks.
 */
object LyricsExtractor {

    private val LRC_TAG_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?]""")

    suspend fun loadForTrack(
        track: Track,
        overridesStore: TrackOverridesStore? = null
    ): TrackLyrics? = withContext(Dispatchers.IO) {
        // 1. User-saved / LRCLib-fetched custom lyrics override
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
                    .map { LyricLine(0L, it) }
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

    fun parseLrc(raw: String): TrackLyrics? {
        val synced = mutableListOf<LyricLine>()
        raw.lineSequence().forEach { line ->
            val matches = LRC_TAG_REGEX.findAll(line).toList()
            if (matches.isEmpty()) return@forEach
            val lyricText = line.replace(LRC_TAG_REGEX, "").trim()
            if (lyricText.isEmpty()) return@forEach

            matches.forEach { m ->
                val min = m.groupValues[1].toLongOrNull() ?: 0L
                val sec = m.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = m.groupValues[3]
                val ms = when (fracRaw.length) {
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    3 -> fracRaw.toLongOrNull() ?: 0L
                    else -> 0L
                }
                synced.add(LyricLine(timestampMs = min * 60_000L + sec * 1_000L + ms, text = lyricText))
            }
        }

        if (synced.isNotEmpty()) {
            return TrackLyrics(lines = synced.sortedBy { it.timestampMs }, isSynced = true)
        }

        val plain = raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("[") }
            .map { LyricLine(0L, it) }
            .toList()
        return if (plain.isNotEmpty()) TrackLyrics(lines = plain, isSynced = false) else null
    }

    fun activeLineIndex(lyrics: TrackLyrics, positionMs: Long): Int {
        if (!lyrics.isSynced || lyrics.lines.isEmpty()) return -1
        var idx = -1
        for (i in lyrics.lines.indices) {
            if (lyrics.lines[i].timestampMs <= positionMs + 150L) {
                idx = i
            } else {
                break
            }
        }
        return idx
    }

    private fun demoOrbitalLyrics(): TrackLyrics = TrackLyrics(
        isSynced = true,
        lines = listOf(
            LyricLine(0L, "ArbitalStar · Real-Time KEMAR HRTF"),
            LyricLine(3_000L, "Warm stereo pads drifting in orbit"),
            LyricLine(6_000L, "Switch to 8D Audio to drag sound 360°"),
            LyricLine(9_000L, "Crisp arpeggios reveal binaural ITD"),
            LyricLine(12_000L, "Try Gyro Lock to anchor audio in space"),
            LyricLine(15_000L, "Rotate your phone · feel the stage stay fixed"),
            LyricLine(18_000L, "Tap any lyric line to seek instantaneously"),
            LyricLine(21_000L, "Zero-jitter C++20 Oboe audio pipeline")
        )
    )

    private fun demoBinauralLyrics(): TrackLyrics = TrackLyrics(
        isSynced = true,
        lines = listOf(
            LyricLine(0L, "Binaural Pulse · Acoustic Localization"),
            LyricLine(4_000L, "High-frequency woodblock transients"),
            LyricLine(8_000L, "Hear front vs. behind pinna cues"),
            LyricLine(12_000L, "Watch the live L/R ear ILD meters"),
            LyricLine(16_000L, "Hold Stereo A/B to hear raw vs. 8D")
        )
    )
}
