// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.labels

import androidx.compose.runtime.Immutable

/**
 * Three-tier plain-language label for every user-facing switch and control in ArbitalStar.
 *
 * UI rule:
 * - [plainName] is the primary visible label.
 * - [whatItDoes] is the one-line jargon-free subtitle.
 * - Tapping the info icon (`i`) reveals [ifCurious].
 * - Tapping "More" reveals [technicalName] and [technicalDetails] (the only place jargon appears).
 */
@Immutable
data class SwitchLabel(
    val plainName: String,
    val whatItDoes: String,
    val ifCurious: String,
    val technicalName: String
)

enum class SwitchGroup(val plainTitle: String) {
    MOVEMENT("Movement"),
    SPACE("Space"),
    PLAYBACK("Playback"),
    HEAD_MODEL("Head model"),
    EXPORT("Export"),
    CAMERA("Camera")
}

enum class SwitchId(val group: SwitchGroup) {
    // Core dynamics & playback
    LIMITER_TRUE_PEAK(SwitchGroup.PLAYBACK),
    LUFS_NORMALIZER(SwitchGroup.PLAYBACK),
    DYNAMIC_LOUDNESS(SwitchGroup.PLAYBACK),
    DYNAMIC_EQ(SwitchGroup.PLAYBACK),
    VARISPEED(SwitchGroup.PLAYBACK),
    WSOLA(SwitchGroup.PLAYBACK),
    GAPLESS(SwitchGroup.PLAYBACK),
    GAPLESS_CROSSFADE(SwitchGroup.PLAYBACK),
    PITCH_SHIFT(SwitchGroup.PLAYBACK),
    FORMANT_PRESERVE(SwitchGroup.PLAYBACK),
    AUDIO_BALANCE(SwitchGroup.PLAYBACK),
    EQUALIZER(SwitchGroup.PLAYBACK),

    // Space / Room acoustics
    RT60(SwitchGroup.SPACE),
    DRY_WET(SwitchGroup.SPACE),
    AIR_ABSORPTION(SwitchGroup.SPACE),
    BASS_ANCHOR(SwitchGroup.SPACE),
    ROOM_SIZE(SwitchGroup.SPACE),
    WALL_MATERIAL(SwitchGroup.SPACE),
    MIX_TIME(SwitchGroup.SPACE),
    STEREO_WIDTH(SwitchGroup.SPACE),
    DISTANCE_ROLLOFF(SwitchGroup.SPACE),
    LISTENER_OFFSET(SwitchGroup.SPACE),
    EARLY_REFLECTION_HRTF(SwitchGroup.SPACE),
    DOPPLER_SHIFT(SwitchGroup.SPACE),

    // Movement
    AZIMUTH_ORBIT(SwitchGroup.MOVEMENT),
    MOTION_RATE(SwitchGroup.MOVEMENT),
    ELEVATION_BOB(SwitchGroup.MOVEMENT),
    GYRO_LOCK(SwitchGroup.MOVEMENT),
    MAGNETOMETER_DRIFT(SwitchGroup.MOVEMENT),

    // Head model / HRTF
    HRTF_DATASET(SwitchGroup.HEAD_MODEL),
    PINNA_SIZE(SwitchGroup.HEAD_MODEL),
    NEAR_FIELD_HRTF(SwitchGroup.HEAD_MODEL),
    ELEVATION_NOTCH(SwitchGroup.HEAD_MODEL),
    FRONT_BACK_EQ(SwitchGroup.HEAD_MODEL),
    ELEVATION_EQ(SwitchGroup.HEAD_MODEL),
    PACK_CROSSFADE(SwitchGroup.HEAD_MODEL),
    MIN_PHASE_HRIR(SwitchGroup.HEAD_MODEL),
    INTERP_MODE(SwitchGroup.HEAD_MODEL),
    DIFFUSE_FIELD_EQ(SwitchGroup.HEAD_MODEL),
    ENHANCED_ELEVATION(SwitchGroup.HEAD_MODEL),

    // Export controls
    MONO_TO_3D(SwitchGroup.EXPORT),
    ROOM_TAIL(SwitchGroup.EXPORT),
    FADE_IN_OUT(SwitchGroup.EXPORT),
    OUTPUT_FORMAT(SwitchGroup.EXPORT),
    OUTPUT_BITRATE(SwitchGroup.EXPORT),
    OUTPUT_SAMPLE_RATE(SwitchGroup.EXPORT),

    // Shared plain-language camera entries from registry spec
    AE_AF_LOCK(SwitchGroup.CAMERA),
    EV_BIAS(SwitchGroup.CAMERA),
    SHUTTER_ANGLE(SwitchGroup.CAMERA),
    ISO(SwitchGroup.CAMERA),
    WB_KELVIN(SwitchGroup.CAMERA),
    TINT(SwitchGroup.CAMERA)
}

/**
 * Single central registry for every switch and control in ArbitalStar.
 * Every UI control must resolve its display copy from here.
 */
object SwitchLabelRegistry {

    private val labels: Map<SwitchId, SwitchLabel> = linkedMapOf(
        // Required rewrites (32 core spec entries)
        SwitchId.LIMITER_TRUE_PEAK to SwitchLabel(
            plainName = "Peak guard",
            whatItDoes = "Stops sudden loud spikes from cracking.",
            ifCurious = "Looks a fraction of a millisecond ahead and gently turns down peaks before they distort.",
            technicalName = "limiter / true-peak (4x oversampled -1.0 dBTP lookahead limiter & 18 Hz DC blocker)"
        ),
        SwitchId.LUFS_NORMALIZER to SwitchLabel(
            plainName = "Even volume",
            whatItDoes = "Every track plays at the same loudness.",
            ifCurious = "Measures perceived loudness across the track so quiet songs and loud songs match.",
            technicalName = "LUFS normalizer (ITU-R BS.1770-4 / EBU R128 K-weighted loudness)"
        ),
        SwitchId.DYNAMIC_LOUDNESS to SwitchLabel(
            plainName = "Auto-adjust bass",
            whatItDoes = "Boosts low end when you're listening quietly.",
            ifCurious = "Human ears hear less bass and sparkle at low volume, so this gently restores warmth when quiet.",
            technicalName = "dynamic loudness (ISO 226 equal-loudness contour compensation)"
        ),
        SwitchId.RT60 to SwitchLabel(
            plainName = "Echo length",
            whatItDoes = "How long the room rings after a sound.",
            ifCurious = "Short values feel like a padded booth; long values sound like a stone concert hall.",
            technicalName = "RT60 (reverb decay time to -60 dB in 16-line Hadamard FDN)"
        ),
        SwitchId.DRY_WET to SwitchLabel(
            plainName = "Room amount",
            whatItDoes = "How much room you hear.",
            ifCurious = "Zero is completely dry headphones; higher values blend in more reflections from the virtual room.",
            technicalName = "dry/wet (distance-coupled early reflection & late reverb wet mix ratio)"
        ),
        SwitchId.AIR_ABSORPTION to SwitchLabel(
            plainName = "Distance fade",
            whatItDoes = "High sounds fade as they travel farther.",
            ifCurious = "Real air softens sharp highs over distance, making far sounds feel genuinely farther away.",
            technicalName = "air absorption (ISO 9613-1 atmospheric HF roll-off filter)"
        ),
        SwitchId.BASS_ANCHOR to SwitchLabel(
            plainName = "Keep bass centered",
            whatItDoes = "Low bass stays in the middle.",
            ifCurious = "Keeps deep kick drums and sub-bass solid in the center while instruments move around you.",
            technicalName = "bass anchor (phase-coherent 4th-order Linkwitz-Riley LR4 crossover @ 90 Hz)"
        ),
        SwitchId.VARISPEED to SwitchLabel(
            plainName = "Speed (pitch changes)",
            whatItDoes = "Playback speed — pitch changes with it.",
            ifCurious = "Works like a vinyl record or tape deck: slower sounds deeper and dreamier, faster sounds higher.",
            technicalName = "varispeed (coupled tempo + pitch sample-rate resampling)"
        ),
        SwitchId.WSOLA to SwitchLabel(
            plainName = "Speed (pitch stays the same)",
            whatItDoes = "Playback speed — pitch stays locked.",
            ifCurious = "Stretches or speeds up the beat while keeping voices and instruments in their original key.",
            technicalName = "WSOLA (Waveform Similarity Overlap-Add formant-preserving time-stretch)"
        ),
        SwitchId.HRTF_DATASET to SwitchLabel(
            plainName = "Head model",
            whatItDoes = "Different ear-shape models — each one is one ear shape.",
            ifCurious = "Everyone's outer ear shapes sound differently; picking a closer match makes 3D placement snap into focus.",
            technicalName = "HRTF dataset (measured binaural HRIR spherical table)"
        ),
        SwitchId.PINNA_SIZE to SwitchLabel(
            plainName = "Ear size",
            whatItDoes = "Smaller ear = brighter. Larger ear = darker.",
            ifCurious = "Adjusts the size of the virtual outer ear to match how your own ears hear height and front-back.",
            technicalName = "pinna size (HRIR time-axis resampling pinna scale XS..XL)"
        ),
        SwitchId.NEAR_FIELD_HRTF to SwitchLabel(
            plainName = "Close-up detail",
            whatItDoes = "Extra clarity when the sound is right next to you.",
            ifCurious = "Adds natural warmth and stronger side separation when a sound comes within arm's reach.",
            technicalName = "near-field HRTF (< 1 m parallax ITD, head-shadow ILD & proximity bass)"
        ),
        SwitchId.ELEVATION_NOTCH to SwitchLabel(
            plainName = "Height cue",
            whatItDoes = "Sounds above and below feel easier to place.",
            ifCurious = "Shapes a subtle frequency dip that your brain uses to tell if a sound is overhead or down low.",
            technicalName = "elevation notch (elevation-tracking 4.5-9 kHz Q=4 pinna notch)"
        ),
        SwitchId.FRONT_BACK_EQ to SwitchLabel(
            plainName = "Front-back cue",
            whatItDoes = "Slight brightness change for sounds behind you.",
            ifCurious = "Your outer ears softly shade sounds from behind, helping stop rear sounds from flipping to the front.",
            technicalName = "front-back EQ (-1.5 dB @ 3 kHz rear-hemisphere spectral micro-tilt)"
        ),
        SwitchId.GAPLESS to SwitchLabel(
            plainName = "No gaps",
            whatItDoes = "Continuous playback with no pause.",
            ifCurious = "Preloads the next song ahead of time so live albums and DJ mixes flow seamlessly.",
            technicalName = "gapless (dual-slot wait-free SPSC ring buffer boundary handoff)"
        ),
        SwitchId.PACK_CROSSFADE to SwitchLabel(
            plainName = "Smooth model switch",
            whatItDoes = "Change head models without a click.",
            ifCurious = "Lines up timing between two head models and blends them gently when you compare them.",
            technicalName = "pack crossfade (ITD-aligned 24 ms / 120 ms raised-cosine HRTF hot-swap)"
        ),
        SwitchId.DYNAMIC_EQ to SwitchLabel(
            plainName = "Adaptive tone",
            whatItDoes = "Automatically tames one chosen frequency when it gets too loud.",
            ifCurious = "Steps in only when harsh upper-midrange peaks jump out, leaving quiet passages untouched.",
            technicalName = "dynamic EQ (1-band envelope-following attenuation @ 3 kHz)"
        ),
        SwitchId.AZIMUTH_ORBIT to SwitchLabel(
            plainName = "Movement",
            whatItDoes = "Sound circles around your head.",
            ifCurious = "Moves the virtual sound stage along a 3D path around you instead of staying parked in front.",
            technicalName = "azimuth orbit (automated 3D spherical choreography path)"
        ),
        SwitchId.MOTION_RATE to SwitchLabel(
            plainName = "Speed",
            whatItDoes = "How fast it circles.",
            ifCurious = "Controls how many seconds it takes for the sound to complete one full trip around your head.",
            technicalName = "motion rate (angular path velocity in deg/s)"
        ),
        SwitchId.ELEVATION_BOB to SwitchLabel(
            plainName = "Height sway",
            whatItDoes = "Subtle up-and-down movement.",
            ifCurious = "Gently lifts and lowers the sound as it travels so the motion feels three-dimensional.",
            technicalName = "elevation bob (sinusoidal vertical elevation modulation)"
        ),
        SwitchId.GYRO_LOCK to SwitchLabel(
            plainName = "Follow your head",
            whatItDoes = "Sound stays put in the room when you turn your head.",
            ifCurious = "Uses your phone's motion sensor to anchor the music in place while you look around.",
            technicalName = "gyro lock (200 Hz quaternion head tracking with SO(3) SLERP prediction)"
        ),
        SwitchId.ROOM_SIZE to SwitchLabel(
            plainName = "Room size",
            whatItDoes = "How big the space feels.",
            ifCurious = "Bigger rooms space out the first wall echoes so the music sounds like it's in a wider venue.",
            technicalName = "room size (virtual shoebox width/depth/height in meters)"
        ),
        SwitchId.WALL_MATERIAL to SwitchLabel(
            plainName = "Wall type",
            whatItDoes = "What the walls are made of — changes how much echo you hear.",
            ifCurious = "Soft carpet soaks up high frequencies while glass and concrete reflect bright, crisp echoes.",
            technicalName = "wall material (3-band frequency-dependent surface absorption coefficients)"
        ),
        SwitchId.MIX_TIME to SwitchLabel(
            plainName = "Echo start",
            whatItDoes = "When the first echoes begin and the tail takes over.",
            ifCurious = "Controls the brief gap between the direct sound, the wall reflections, and the smooth reverb wash.",
            technicalName = "mix time (early-reflection to FDN late-reverb pre-delay crossover in ms)"
        ),
        SwitchId.MIN_PHASE_HRIR to SwitchLabel(
            plainName = "Clean mode",
            whatItDoes = "Shorter filters, fewer artifacts when moving.",
            ifCurious = "Compacts the ear filter and handles left-right timing separately so fast orbits stay crisp.",
            technicalName = "min-phase HRIR (cepstral minimum-phase reconstruction + separate fractional ITD)"
        ),
        SwitchId.INTERP_MODE to SwitchLabel(
            plainName = "Smooth direction",
            whatItDoes = "How direction changes between points are blended.",
            ifCurious = "Blends tone and timing separately between measured angles to avoid hollow comb-filter swooshes.",
            technicalName = "interp mode (log-magnitude + ITD barycentric spherical interpolation)"
        ),
        SwitchId.AE_AF_LOCK to SwitchLabel(
            plainName = "Lock brightness / Lock focus",
            whatItDoes = "Keep the current setting even if you move the camera.",
            ifCurious = "Stops automatic exposure and focus from hunting when lighting or framing shifts.",
            technicalName = "AE/AF lock (auto-exposure and auto-focus hold)"
        ),
        SwitchId.EV_BIAS to SwitchLabel(
            plainName = "Brightness adjust",
            whatItDoes = "Make the shot brighter or darker than the camera guessed.",
            ifCurious = "Shifts overall exposure up or down in stops without switching to full manual mode.",
            technicalName = "EV bias (exposure value compensation)"
        ),
        SwitchId.SHUTTER_ANGLE to SwitchLabel(
            plainName = "Motion blur (cinema)",
            whatItDoes = "How much blur you get on moving things — 180° is the movie standard.",
            ifCurious = "Ties shutter speed to frame rate so fast motion looks natural and film-like.",
            technicalName = "shutter angle (rotary shutter exposure ratio in degrees)"
        ),
        SwitchId.ISO to SwitchLabel(
            plainName = "Light sensitivity",
            whatItDoes = "How hard the sensor works. Higher = brighter but noisier.",
            ifCurious = "Amplifies the sensor signal in dim rooms at the cost of visible grain.",
            technicalName = "ISO (sensor analog/digital gain sensitivity)"
        ),
        SwitchId.WB_KELVIN to SwitchLabel(
            plainName = "Light color",
            whatItDoes = "Match the orange of sunset or the blue of shade.",
            ifCurious = "Sets the color temperature in Kelvin so white objects stay neutral under any lamp.",
            technicalName = "WB Kelvin (white-balance correlated color temperature)"
        ),
        SwitchId.TINT to SwitchLabel(
            plainName = "Green-pink correction",
            whatItDoes = "Fix fluorescent green lights or pink shade.",
            ifCurious = "Balances the green-magenta axis that color temperature alone cannot fix.",
            technicalName = "tint (green-magenta white balance axis shift)"
        ),

        // Additional ArbitalStar controls so EVERY switch in the app is registered
        SwitchId.GAPLESS_CROSSFADE to SwitchLabel(
            plainName = "Track blend time",
            whatItDoes = "How gently one song fades into the next.",
            ifCurious = "Zero plays songs back-to-back with zero overlap; higher values overlap the endings smoothly.",
            technicalName = "gapless crossfade (sample-accurate 0-200 ms boundary crossfader)"
        ),
        SwitchId.PITCH_SHIFT to SwitchLabel(
            plainName = "Pitch",
            whatItDoes = "Make voices and instruments higher or lower.",
            ifCurious = "Moves the musical key up or down in semitones without changing how fast the song plays.",
            technicalName = "pitch shift (independent post-WSOLA pitch ratio 2^(semitones/12))"
        ),
        SwitchId.FORMANT_PRESERVE to SwitchLabel(
            plainName = "Natural voice tone",
            whatItDoes = "Keeps voices sounding human when you change pitch.",
            ifCurious = "Prevents the squeaky chipmunk or giant-monster tone when shifting pitch far from original.",
            technicalName = "formant preserve (spectral envelope / vocal tract formant preservation)"
        ),
        SwitchId.AUDIO_BALANCE to SwitchLabel(
            plainName = "Left / right balance",
            whatItDoes = "Shift the mix slightly toward your left or right ear.",
            ifCurious = "Handy if one earbud sits looser or one ear hears a bit quieter than the other.",
            technicalName = "L/R channel balance (smoothed stereo gain pan)"
        ),
        SwitchId.EQUALIZER to SwitchLabel(
            plainName = "Tone bands",
            whatItDoes = "Boost or trim bass, mids, and treble.",
            ifCurious = "Lets you tailor the frequency balance to your headphones or personal taste.",
            technicalName = "5-band RBJ peaking EQ (60 / 230 / 910 / 3600 / 14000 Hz)"
        ),
        SwitchId.STEREO_WIDTH to SwitchLabel(
            plainName = "Stage width",
            whatItDoes = "How wide apart the left and right sound feels.",
            ifCurious = "Zero puts the whole track in one moving point; wider spreads instruments across a big arc.",
            technicalName = "stereo spread (virtual speaker angular aperture 0-60 deg)"
        ),
        SwitchId.DISTANCE_ROLLOFF to SwitchLabel(
            plainName = "Distance volume drop",
            whatItDoes = "Makes distant sounds get naturally quieter.",
            ifCurious = "Follows real-world acoustics so moving the orb away lowers its loudness realistically.",
            technicalName = "distance rolloff (physical 1/r^alpha inverse distance attenuation LUT)"
        ),
        SwitchId.LISTENER_OFFSET to SwitchLabel(
            plainName = "Seat position",
            whatItDoes = "Sit closer to the left or right wall of the room.",
            ifCurious = "Makes reflections from the closer wall arrive slightly earlier for an off-center room feel.",
            technicalName = "listener offset (asymmetric listener X/Z room coordinate)"
        ),
        SwitchId.EARLY_REFLECTION_HRTF to SwitchLabel(
            plainName = "3D wall echoes",
            whatItDoes = "Gives each wall reflection its own 3D direction.",
            ifCurious = "Places echoes from the ceiling, floor, and four walls using your chosen head model.",
            technicalName = "early reflection HRTF (worker-computed 6-wall image-source HRIR)"
        ),
        SwitchId.DOPPLER_SHIFT to SwitchLabel(
            plainName = "Passing pitch effect",
            whatItDoes = "Subtle pitch swoosh when sound zooms past you.",
            ifCurious = "Just like a passing car horn, moving toward you shifts pitch slightly up and away slightly down.",
            technicalName = "Doppler shift (velocity-coupled fractional delay pitch scaling)"
        ),
        SwitchId.MAGNETOMETER_DRIFT to SwitchLabel(
            plainName = "Compass stability",
            whatItDoes = "Stops head tracking from slowly drifting sideways.",
            ifCurious = "Gently uses the phone's compass to keep forward centered while ignoring metal interference.",
            technicalName = "magnetometer drift correction (TYPE_ROTATION_VECTOR slow yaw fusion)"
        ),
        SwitchId.ELEVATION_EQ to SwitchLabel(
            plainName = "Height brightness",
            whatItDoes = "Adds gentle sparkle above and warmth below.",
            ifCurious = "Reinforces vertical placement on headphones where natural height cues are subtle.",
            technicalName = "elevation HF tilt EQ (+/- 2 dB @ 4 kHz vertical shelf)"
        ),
        SwitchId.DIFFUSE_FIELD_EQ to SwitchLabel(
            plainName = "Flat calibration",
            whatItDoes = "Levels out tonal color from the head model.",
            ifCurious = "Balances the average brightness of an imported head model so it doesn't sound boxy or tinny.",
            technicalName = "diffuse-field EQ normalization (inverse average HRIR magnitude correction)"
        ),
        SwitchId.ENHANCED_ELEVATION to SwitchLabel(
            plainName = "Extra 3D depth",
            whatItDoes = "Makes height and distance feel more dramatic.",
            ifCurious = "Emphasizes vertical and chest/shoulder cues for a bigger, more theatrical 3D stage.",
            technicalName = "enhanced elevation (parallel overhead/chest/pinna spatial cues)"
        ),
        SwitchId.MONO_TO_3D to SwitchLabel(
            plainName = "Mono to 3D",
            whatItDoes = "Turns single-channel recordings into wide, natural 3D.",
            ifCurious = "Keeps drums and beats tight in the center while spreading vocals and instruments smoothly into the room.",
            technicalName = "mono-to-8D upmix (HPSS percussive/harmonic split + 6-tap allpass decorrelation)"
        ),
        SwitchId.ROOM_TAIL to SwitchLabel(
            plainName = "Echo ending",
            whatItDoes = "Leaves extra time at the end so room echo fades naturally.",
            ifCurious = "Prevents the exported file from cutting off abruptly while the virtual room is still ringing.",
            technicalName = "room tail pad (3x RT60 / fixed silence tail appended for FDN decay)"
        ),
        SwitchId.FADE_IN_OUT to SwitchLabel(
            plainName = "Smooth start & end",
            whatItDoes = "Gently fades the volume in at the start and out at the end.",
            ifCurious = "Useful when trimming a clip so it starts and finishes cleanly with no abrupt cut.",
            technicalName = "fade in/out (0-5000 ms linear/cosine edge gain ramps)"
        ),
        SwitchId.OUTPUT_FORMAT to SwitchLabel(
            plainName = "File format",
            whatItDoes = "Choose lossless quality or a smaller shareable file.",
            ifCurious = "WAV and FLAC keep every detail; M4A and MP3 make much smaller files for sharing.",
            technicalName = "output container & codec (WAV 16/24/32f, FLAC, M4A AAC, MP3)"
        ),
        SwitchId.OUTPUT_BITRATE to SwitchLabel(
            plainName = "Audio quality (bitrate)",
            whatItDoes = "Higher numbers sound clearer; lower numbers make smaller files.",
            ifCurious = "For M4A and MP3 exports, 256-320 kbps is virtually indistinguishable from lossless.",
            technicalName = "compressed encoder target bitrate (128 / 192 / 256 / 320 kbps)"
        ),
        SwitchId.OUTPUT_SAMPLE_RATE to SwitchLabel(
            plainName = "Sample rate",
            whatItDoes = "How finely the audio is captured per second.",
            ifCurious = "48 kHz matches ArbitalStar's native engine; 44.1 kHz matches CDs; 96 kHz is studio hi-res.",
            technicalName = "output sample rate (44.1 / 48 / 96 kHz polyphase sinc SRC)"
        )
    )

    fun get(id: SwitchId): SwitchLabel =
        labels[id] ?: error("Missing SwitchLabel entry for $id")

    fun all(): Map<SwitchId, SwitchLabel> = labels

    fun byGroup(group: SwitchGroup): List<Pair<SwitchId, SwitchLabel>> =
        SwitchId.entries.filter { it.group == group }.map { it to get(it) }
}
