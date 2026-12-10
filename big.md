# ArbitalStar — Architecture & Engineering Reference (`big.md`)

> Native Android lossless music player with a custom **C++20 / Oboe / NDK MediaCodec** audio engine, real-time **MIT KEMAR HRTF** 8D spatializer, 5-band parametric EQ, Room persistence, and a **Jetpack Compose** glassmorphism + claymorphism UI.

---

## 1. Tech Stack & Project Layout

| Layer | Technologies |
| :--- | :--- |
| **UI / Navigation** | Jetpack Compose (Material 3 BOM `2026.12.00`), Navigation Compose `2.10.2`, custom Canvas drawing (`AppIcons`, `SpatialStageCanvas`, `EqualizerScreen`), `androidx.palette` dynamic artwork theming |
| **State & DI** | Manual `AppContainer` + `AppViewModelFactory`, Kotlin Coroutines & `StateFlow` |
| **Storage & Library** | Android `MediaStore` (`MediaStoreScanner`), `MediaMetadataRetriever` (`MetadataExtractor`), Room `2.8.5` (`playlists`, `playlist_tracks`, `queue_entries`), `SharedPreferences` exact-millisecond checkpoint |
| **Native Audio & DSP** | C++20 (`-std=c++20`), Google Oboe `1.11.2`, Android NDK `AMediaExtractor` / `AMediaCodec`, lock-free SPSC `RingAudioBuffer`, `DspChain` (`GainNode` -> `EqualizerNode` -> `SpatializerNode` -> `Limiter`), KEMAR HRTF (`assets/hrtf/kemar_full.bin`, 710 entries, 128 taps @ 48 kHz) |

### Key Package Structure (`app/src/main/`)
- `java/com/sniperoftdm/arbitalstar/app/` — `AppContainer`, `AppViewModelFactory`, `ArtworkLoader`
- `java/com/sniperoftdm/arbitalstar/engine/` — `SpatialEngine` interface, `OboeSpatialEngine`, `NativeSpatialBridge`, `SpatialCoordinates`, `SpatialPath`, `SpatialPathGenerator`
- `java/com/sniperoftdm/arbitalstar/library/` — `LibraryRepository`, `DefaultLibraryRepository`, `scanner/MediaStoreScanner`, `db/` (`LibraryDatabase`, DAOs, Entities), `model/LibraryModels`
- `java/com/sniperoftdm/arbitalstar/extractors/` — `CollectionExtractors`, `MetadataExtractor`, `PlaylistCodec` (M3U/M3U8)
- `java/com/sniperoftdm/arbitalstar/queue/` — `QueueManager`, `DefaultQueueManager`, `PlaybackCheckpointStore`, `QueueModels`
- `java/com/sniperoftdm/arbitalstar/ui/` — `navigation/ArbitalNavGraph`, `theme/GlassClayTheme`, `common/` (`GlassClayComponents`, `AppIcons`, `TrackArtworkBox`), `permission/AudioPermissionGate`, `player/`, `wheel/`, `library/`, `equalizer/`, `spatial/`, `viewmodel/`
- `cpp/` — `jni/SpatialEngineBridge.cpp`, `player/` (`OboeAudioPlayer`, `MediaCodecDecoder`, `RingAudioBuffer`), `dsp/` (`DspChain`, `AudioProcessorNode`, `eq/EqualizerNode`, `eq/BiquadFilter`, `spatial/SpatializerNode`, `spatial/HrtfDatabase`, `spatial/PartitionedConvolver`, `dynamics/GainNode`, `dynamics/Limiter`)

---

## 2. How the App Works Under the Hood

### 2.1 Application Lifecycle & Dependency Graph
1. `ArbitalStarApp.onCreate()` instantiates `AppContainer(applicationContext)`.
2. `AppContainer` holds singletons scoped to `appScope` (`SupervisorJob() + Dispatchers.Default`):
   - `LibraryDatabase` (Room SQLite `arbiter_player.db`)
   - `MediaStoreScanner` + `DefaultLibraryRepository`
   - `PlaybackCheckpointStore` + `DefaultQueueManager`
   - `OboeSpatialEngine` (the `SpatialEngine` implementation)
   - `ArtworkLoader` (48-slot `LruCache<Long, ArtworkResult>` + `Palette` extractor)
   - `AppViewModelFactory`
3. `MainActivity` enables edge-to-edge dark system bars, binds an activity-scoped `PlaybackViewModel`, collects `currentArtwork`, wraps the tree in `GlassClayTheme(artworkPalette = currentArtwork.palette)`, and gates the UI behind `AudioPermissionGate` (`READ_MEDIA_AUDIO` on API 33+, `READ_EXTERNAL_STORAGE` on API 26–32).
4. Once permission is granted, `PlaybackViewModel.onPermissionGranted()` initializes `OboeSpatialEngine`, triggers `libraryRepository.rescan()`, and restores any saved queue + exact millisecond resume position via `queueManager.restore(...)`.
5. `MainActivity.onStop()` calls `playbackViewModel.savePositionNow()` which synchronously commits (`SharedPreferences.commit()`) the current track ID, queue index, millisecond position, shuffle, and repeat mode.

### 2.2 Kotlin <-> JNI <-> C++20 Audio & KEMAR HRTF Pipeline

```
[MediaStore / File URI]
   │  ContentResolver.openFileDescriptor(uri, "r") -> ParcelFileDescriptor (fd)
   ▼
OboeSpatialEngine (Kotlin) ──JNI──▶ NativeSpatialEngine / SpatialEngineBridge.cpp
   │                                       │
   │  100ms Poller (position/EOS)          ▼
   │  33ms Algorithmic Path Job      OboeAudioPlayer (C++)
   │                                   ├── MediaCodecDecoder (decode thread)
   │                                   │     AMediaExtractor -> AMediaCodec -> float stereo
   │                                   │     writes into Lock-Free SPSC RingAudioBuffer
   │                                   └── oboe::AudioStreamDataCallback::onAudioReady()
   │                                         reads RingAudioBuffer -> runs DspChain:
   │                                           1. GainNode (master volume)
   │                                           2. EqualizerNode (5 RBJ peaking biquads)
   │                                           3. SpatializerNode (KEMAR HRTF binaural DSP)
   │                                           4. Limiter (-1 dBFS soft-knee envelope)
   │                                         computes post-DSP L/R RMS atomics
   └─ getVisualizationMetrics() ◀──JNI──── [posX, posY, posZ, rmsL, rmsR]
```

#### Coordinate System (`SpatialCoordinates.kt` & `SpatializerNode.cpp`)
Right-handed listener-centered frame:
- `0°` Azimuth = Front (`x = 0, z = -d`)
- `90°` Azimuth = Right (`x = +d, z = 0`)
- `180°` Azimuth = Behind (`x = 0, z = +d`)
- `270°` Azimuth = Left (`x = -d, z = 0`)
- Elevation `[-90°, +90°]` (`y = d * sin(el)`)

#### HRTF Asset (`assets/hrtf/kemar_full.bin`)
Binary layout parsed by `HrtfDatabase::parseBuffer`:
- 12-byte header: `entryCount` (uint32 = 710), `irLength` (uint32 = 128), `sampleRate` (uint32 = 48000)
- Per entry: `elevationDeg` (float32), `azimuthDeg` (float32), `leftIr[128]` (int16), `rightIr[128]` (int16)
- `getInterpolatedHrir()` finds the 4 nearest neighbors in `(azimuth, elevation)` space using inverse-squared-distance weights and outputs normalized float impulse responses.

#### Headphone Gating & Device Detection
`OboeSpatialEngine` registers an `AudioDeviceCallback` on `AudioManager`. Connected wired headphones/headsets/USB headsets map to `OutputDeviceType.WIRED_HEADPHONES`, A2DP/BLE/hearing aids map to `BLUETOOTH_A2DP`, and built-in speakers map to `SPEAKER`. Native spatialization is gated by `isSpatialEffectivelyActive()`.

### 2.3 Room Database & Queue State Machine
- **Tables (`LibraryDatabase` v1):**
  - `playlists` (`id`, `name`, `description`, `custom_artwork_uri`, `created_at_ms`, `updated_at_ms`)
  - `playlist_tracks` (`entry_id`, `playlist_id` FK CASCADE, `track_id`, `position`)
  - `queue_entries` (`position` PK, `track_id`, `queue_item_uid`)
- **`DefaultQueueManager`:** Maintains `StateFlow<QueueState>` with `unshuffledOrder` preservation, `RepeatMode` (`OFF`, `ALL`, `ONE`), `addNext`, `enqueue`, `move`, `removeAt`, debounced Room persistence (400 ms), and synchronous checkpoint flush.
- **`PlaybackViewModel`:** Single coordinator between `QueueManager` and `SpatialEngine`. Protects native loads with `engineMutex`, handles cold session restore (`isRestoringSession` guard), saves checkpoints every 5 seconds while playing, and drives `currentArtwork` + dynamic `TrackArtworkPalette`.

---

## 3. UI Architecture, Navigation & Gestures

### 3.1 Navigation Graph (`ArbitalNavGraph.kt`)
- **Start destination:** `player` (`PlayerScreen`)
- `player` -> taps title chevron / Wheel CTA -> `wheel` (`WheelScreen`)
- `wheel` -> selecting `Player` pops back to `player`; selecting `Library`, `Equalizer`, or `Spatial` (`8D Audio`) keeps `wheel` underneath on the back stack.
- `library` / `equalizer` / `spatial` -> system Back pops to `wheel`.

### 3.2 Screens & Key Components
1. **`PlayerScreen` + `QueuePeekSheet`:**
   - Blurred album art backdrop (`Modifier.blur(56.dp)` on API 31+, `AmbientGradientBackground` fallback).
   - `AlbumCoverCarousel`: `HorizontalPager` synced bidirectionally with `queueState.currentIndex` via `settledPage`, scaling paused artwork down (`0.92f`).
   - `TrackMetadataHeader`: tappable title pill with pulsing chevron to open `WheelScreen`.
   - `PlayerSeekPanel`: `ClaySlider` bound to `positionMs` / `durationMs` with local scrub override until release.
   - `PlaybackControlsRow`: Shuffle, Previous (restarts track if `positionMs > 3000ms`), morphing Play/Pause (`AppIcons.PlayPauseMorph`), Next, Repeat (`OFF` / `ALL` / `ONE`).
   - `QueuePeekSheet`: draggable bottom sheet (`68.dp` resting peek) showing `"Next:"` track; expands to a reorderable (`DragHandle` vertical drag) and swipe-left-to-remove queue list.
2. **`WheelScreen`:**
   - Split stage: left animated `WheelInfoPanel` + right 60fps custom-physics vertical infinite looping wheel (`WheelPhysics`: dragging, momentum coasting `0.935f`, spring snapping, velocity-gated zoom `620 dp/s`, haptic slot detents, and top `WheelNowPlayingBar` returning to `Player`).
3. **`LibraryScreen` + `LibraryDetailOverlay` + `LibraryDialogs`:**
   - Expanding glass Search pill (`TextFieldState`), sliding clay segmented tabs (`Songs`, `Albums`, `Artists`, `Playlists`), 3 sort chips (`A-Z`, `Recent`, `Artist`), song context menu (`Play Next`, `Add to Queue`, `Add to Playlist`), and full-screen `LibraryDetailOverlay` with Play All / Shuffle / Playlist Delete.
4. **`EqualizerScreen`:**
   - Power `ClayToggleSwitch`, 60fps `ResponseCurveCanvas` (Catmull-Rom spline across log-frequency axis `60, 230, 910, 3600, 14000 Hz` over 32 RMS-modulated spectrum bars), 5 `VerticalEqBandSlider` grooves with `0 dB` snap & haptic pulse, 5 presets (`Flat`, `Bass Boost`, `Vocal`, `Treble`, `Spatial`) + `Custom` chip, and Reset button.
5. **`SpatialScreen` + `SpatialStageCanvas`:**
   - `Stereo | HRTF` sliding segmented toggle, headphone warning banner, 60fps top-down circular radar (`SpatialStageCanvas`) with concentric distance rings, glowing orb trail, RMS-driven directional wavefront arcs, cardinal crossing haptics (`0°`, `90°`, `180°`, `270°`), live Azimuth/Distance/Elevation readout cards, Auto-Orbit + Random 3D + Orbit Speed, Distance/Elevation sliders, and animated spring-snap presets (`Front`, `Left`, `Right`, `Behind`).
