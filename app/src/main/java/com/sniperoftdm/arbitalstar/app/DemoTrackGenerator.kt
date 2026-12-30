// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.app

import android.content.Context
import com.sniperoftdm.arbitalstar.library.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Generates crisp, musical 48 kHz 16-bit stereo WAV demo tracks into app cache on demand
 * so KEMAR HRTF 8D audio, 5-band EQ, and queue/carousel controls work even on devices
 * with zero local music files.
 */
class DemoTrackGenerator(private val context: Context) {

    suspend fun ensureDemoTracks(): List<Track> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "demo_audio").apply { mkdirs() }
        val track1File = File(dir, "orbital_horizon_demo.wav")
        val track2File = File(dir, "binaural_pulse_demo.wav")

        if (!track1File.exists() || track1File.length() < 44_100L) {
            generateOrbitalHorizonWav(track1File, durationSec = 24)
        }
        if (!track2File.exists() || track2File.length() < 44_100L) {
            generateBinauralPulseWav(track2File, durationSec = 20)
        }

        val nowSec = System.currentTimeMillis() / 1000L
        listOf(
            Track(
                id = DEMO_TRACK_1_ID,
                contentUri = "file://${track1File.absolutePath}",
                filePath = track1File.absolutePath,
                title = "Orbital Horizon (8D Demo)",
                artistId = -101L,
                artistName = "ArbitalStar Synth",
                albumArtistName = "ArbitalStar",
                albumId = -201L,
                albumName = "KEMAR Spatial Showcase",
                trackNumber = 1,
                discNumber = 1,
                year = 2026,
                durationMs = 24_000L,
                sizeBytes = track1File.length(),
                dateAddedSec = nowSec,
                dateModifiedSec = nowSec,
                genre = "Electronic",
                artworkUri = null
            ),
            Track(
                id = DEMO_TRACK_2_ID,
                contentUri = "file://${track2File.absolutePath}",
                filePath = track2File.absolutePath,
                title = "Binaural Pulse (Acoustic Test)",
                artistId = -101L,
                artistName = "ArbitalStar Synth",
                albumArtistName = "ArbitalStar",
                albumId = -201L,
                albumName = "KEMAR Spatial Showcase",
                trackNumber = 2,
                discNumber = 1,
                year = 2026,
                durationMs = 20_000L,
                sizeBytes = track2File.length(),
                dateAddedSec = nowSec,
                dateModifiedSec = nowSec,
                genre = "Ambient",
                artworkUri = null
            )
        )
    }

    /**
     * Warm ambient synth chord progression (Am9 -> Fmaj7 -> Cmaj9 -> G6) with bright plucked
     * arpeggio and crisp percussive transients designed to maximize KEMAR pinna localization.
     */
    private fun generateOrbitalHorizonWav(file: File, durationSec: Int) {
        val sampleRate = 48_000
        val totalFrames = sampleRate * durationSec
        val pcm = ShortArray(totalFrames * 2)

        // 4 chords x 3 seconds each, repeating twice over 24 seconds
        val chords = arrayOf(
            doubleArrayOf(220.0, 261.63, 329.63, 392.00, 493.88), // Am9
            doubleArrayOf(174.61, 220.00, 261.63, 329.63, 392.00), // Fmaj7
            doubleArrayOf(130.81, 196.00, 246.94, 293.66, 329.63), // Cmaj9
            doubleArrayOf(196.00, 246.94, 293.66, 329.63, 440.00)  // G6
        )
        val arpPattern = intArrayOf(0, 2, 4, 3, 1, 4, 2, 3)
        val beatDur = 0.50 // 120 BPM
        val sixteenthDur = beatDur / 2.0 // 8th-note plucks

        var noiseState = 0x12345678L

        for (i in 0 until totalFrames) {
            val t = i.toDouble() / sampleRate
            val chordIdx = ((t / 3.0).toInt()) % chords.size
            val chordLocalT = t % 3.0
            val chord = chords[chordIdx]

            // Smooth chord pad envelope
            val padEnv = (chordLocalT / 0.18).coerceAtMost(1.0) *
                ((3.0 - chordLocalT) / 0.15).coerceAtMost(1.0)
            var padL = 0.0
            var padR = 0.0
            for (n in chord.indices) {
                val f = chord[n]
                val detune = if (n % 2 == 0) 1.002 else 0.998
                padL += sin(2.0 * PI * f * t) * 0.055
                padR += sin(2.0 * PI * (f * detune) * t + 0.4) * 0.055
            }
            // Sub bass fundamental
            val sub = sin(2.0 * PI * (chord[0] * 0.5) * t) * 0.16 * padEnv

            // Bright plucked arpeggio (rich harmonics for clear HRTF localization)
            val stepIdx = (t / sixteenthDur).toInt()
            val stepLocalT = t % sixteenthDur
            val arpFreq = chord[arpPattern[stepIdx % arpPattern.size]] * 2.0
            val pluckEnv = exp(-stepLocalT * 11.5)
            val pluck = (
                sin(2.0 * PI * arpFreq * t) * 0.55 +
                    sin(2.0 * PI * arpFreq * 2.0 * t) * 0.28 +
                    sin(2.0 * PI * arpFreq * 3.0 * t) * 0.14
                ) * pluckEnv * 0.24

            // Kick on every beat + crisp broadband hi-hat transient on offbeats
            val beatLocalT = t % beatDur
            val kickFreq = 48.0 + 95.0 * exp(-beatLocalT * 32.0)
            val kick = sin(2.0 * PI * kickFreq * beatLocalT) * exp(-beatLocalT * 12.0) * 0.24

            val offbeatT = (t + beatDur * 0.5) % beatDur
            noiseState = (noiseState * 1664525L + 1013904223L) and 0xFFFFFFFFL
            val white = ((noiseState.toDouble() / 0xFFFFFFFFL.toDouble()) * 2.0 - 1.0)
            val hat = white * exp(-offbeatT * 65.0) * 0.11

            // Gentle fade in/out at track boundaries
            val edgeEnv = (t / 0.08).coerceAtMost(1.0) * ((durationSec - t) / 0.25).coerceAtMost(1.0)
            val sampleL = ((padL * padEnv + sub + pluck * 1.05 + kick + hat * 0.92) * edgeEnv).coerceIn(-0.95, 0.95)
            val sampleR = ((padR * padEnv + sub + pluck * 0.95 + kick + hat * 1.08) * edgeEnv).coerceIn(-0.95, 0.95)

            pcm[i * 2] = (sampleL * 32767.0).toInt().toShort()
            pcm[i * 2 + 1] = (sampleR * 32767.0).toInt().toShort()
        }

        writeWav16Stereo(file, sampleRate, pcm)
    }

    /**
     * Rhythmic marimba + crisp acoustic woodblock pulse ideal for demonstrating
     * front/back/elevation HRTF cues and live L/R ILD meters.
     */
    private fun generateBinauralPulseWav(file: File, durationSec: Int) {
        val sampleRate = 48_000
        val totalFrames = sampleRate * durationSec
        val pcm = ShortArray(totalFrames * 2)

        val scale = doubleArrayOf(261.63, 293.66, 329.63, 392.00, 440.00, 523.25, 587.33, 659.25)
        val stepDur = 0.25
        var noiseState = 0xCAFEBABEL

        for (i in 0 until totalFrames) {
            val t = i.toDouble() / sampleRate
            val step = (t / stepDur).toInt()
            val localT = t % stepDur

            val noteFreq = scale[(step * 3 + (step / 4)) % scale.size]
            val marimbaEnv = exp(-localT * 14.0)
            val marimba = (
                sin(2.0 * PI * noteFreq * t) * 0.65 +
                    sin(2.0 * PI * noteFreq * 4.0 * t) * 0.20 * exp(-localT * 30.0)
                ) * marimbaEnv * 0.36

            val drone = (sin(2.0 * PI * 130.81 * t) + 0.5 * sin(2.0 * PI * 196.0 * t)) * 0.09

            noiseState = (noiseState * 1664525L + 1013904223L) and 0xFFFFFFFFL
            val white = ((noiseState.toDouble() / 0xFFFFFFFFL.toDouble()) * 2.0 - 1.0)
            val click = if (step % 2 == 0) white * exp(-localT * 95.0) * 0.14 else 0.0

            val edgeEnv = (t / 0.05).coerceAtMost(1.0) * ((durationSec - t) / 0.20).coerceAtMost(1.0)
            val outL = ((marimba * 1.04 + drone + click) * edgeEnv).coerceIn(-0.95, 0.95)
            val outR = ((marimba * 0.96 + drone + click) * edgeEnv).coerceIn(-0.95, 0.95)

            pcm[i * 2] = (outL * 32767.0).toInt().toShort()
            pcm[i * 2 + 1] = (outR * 32767.0).toInt().toShort()
        }

        writeWav16Stereo(file, sampleRate, pcm)
    }

    /**
     * Generates a 16-second 48 kHz broadband 3D pinna-localization ping WAV designed
     * specifically for the SONICOM 10-step directional ping game.
     * Rich 1-14 kHz transient energy exposes front/back & overhead pinna notches clearly.
     */
    suspend fun ensureCalibrationPingTrack(): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "demo_audio").apply { mkdirs() }
        val pingFile = File(dir, "calibration_ping_3d_v1.wav")
        if (!pingFile.exists() || pingFile.length() < 44_100L) {
            generateCalibrationPingWav(pingFile, durationSec = 16)
        }
        pingFile
    }

    private fun generateCalibrationPingWav(file: File, durationSec: Int) {
        val sampleRate = 48_000
        val totalFrames = sampleRate * durationSec
        val pcm = ShortArray(totalFrames * 2)
        val pulsePeriod = 0.80 // crisp ping every 800 ms
        var noiseState = 0x51A7F3B1L
        var prevNoise = 0.0

        for (i in 0 until totalFrames) {
            val t = i.toDouble() / sampleRate
            val localT = t % pulsePeriod

            noiseState = (noiseState * 1664525L + 1013904223L) and 0xFFFFFFFFL
            val white = (noiseState.toDouble() / 0xFFFFFFFFL.toDouble()) * 2.0 - 1.0
            // Slight high-pass tilt emphasizes 4-14 kHz pinna elevation/front-back cues
            val brightNoise = white - 0.35 * prevNoise
            prevNoise = white

            // Primary broadband click + woody resonant ping at t=0s, subtle echo tap at t=0.14s
            val burst1Env = exp(-localT * 42.0) * (localT / 0.0025).coerceAtMost(1.0)
            val tap2T = (localT - 0.14).coerceAtLeast(0.0)
            val burst2Env = if (localT >= 0.14) exp(-tap2T * 55.0) * (tap2T / 0.002).coerceAtMost(1.0) * 0.55 else 0.0

            val tone1 = (
                sin(2.0 * PI * 784.0 * localT) * 0.45 +
                    sin(2.0 * PI * 1568.0 * localT) * 0.25 +
                    sin(2.0 * PI * 3136.0 * localT) * 0.15
                ) * exp(-localT * 18.0) * (localT / 0.002).coerceAtMost(1.0)

            val tone2 = if (localT >= 0.14) {
                (sin(2.0 * PI * 1046.5 * tap2T) * 0.35 + sin(2.0 * PI * 2093.0 * tap2T) * 0.18) *
                    exp(-tap2T * 24.0) * (tap2T / 0.002).coerceAtMost(1.0) * 0.55
            } else {
                0.0
            }

            // Broadband burst is equal L=R so Point 8D HRTF supplies 100% pure directional ITD/ILD/pinna cues
            val noiseBurst = brightNoise * (burst1Env * 0.42 + burst2Env * 0.34)
            val edgeEnv = (t / 0.02).coerceAtMost(1.0) * ((durationSec - t) / 0.05).coerceAtMost(1.0)
            val sample = ((noiseBurst + tone1 * 0.40 + tone2 * 0.32) * edgeEnv).coerceIn(-0.92, 0.92)
            val s16 = (sample * 32767.0).toInt().toShort()
            pcm[i * 2] = s16
            pcm[i * 2 + 1] = s16
        }

        writeWav16Stereo(file, sampleRate, pcm)
    }

    private fun writeWav16Stereo(file: File, sampleRate: Int, pcm: ShortArray) {
        val dataBytes = pcm.size * 2
        val byteRate = sampleRate * 2 * 2
        BufferedOutputStream(FileOutputStream(file), 65_536).use { out ->
            fun writeAscii(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
            fun writeIntLE(v: Int) {
                out.write(v and 0xFF)
                out.write((v shr 8) and 0xFF)
                out.write((v shr 16) and 0xFF)
                out.write((v shr 24) and 0xFF)
            }
            fun writeShortLE(v: Int) {
                out.write(v and 0xFF)
                out.write((v shr 8) and 0xFF)
            }

            writeAscii("RIFF")
            writeIntLE(36 + dataBytes)
            writeAscii("WAVE")
            writeAscii("fmt ")
            writeIntLE(16)          // PCM chunk size
            writeShortLE(1)         // PCM format
            writeShortLE(2)         // stereo
            writeIntLE(sampleRate)
            writeIntLE(byteRate)
            writeShortLE(4)         // block align
            writeShortLE(16)        // bits per sample
            writeAscii("data")
            writeIntLE(dataBytes)

            val buf = ByteArray(8192)
            var idx = 0
            while (idx < pcm.size) {
                var b = 0
                while (idx < pcm.size && b < buf.size) {
                    val s = pcm[idx++].toInt()
                    buf[b++] = (s and 0xFF).toByte()
                    buf[b++] = ((s shr 8) and 0xFF).toByte()
                }
                out.write(buf, 0, b)
            }
        }
    }

    companion object {
        const val DEMO_TRACK_1_ID = -9001L
        const val DEMO_TRACK_2_ID = -9002L
    }
}
