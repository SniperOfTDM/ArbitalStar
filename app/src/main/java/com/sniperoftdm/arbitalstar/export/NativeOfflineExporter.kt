// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.export

import androidx.annotation.Keep
import com.sniperoftdm.arbitalstar.engine.NativeSpatialEngine

/**
 * JNI bridge to C++20 [arbiter::OfflineExportEngine] inside `libarbiter-spatial-engine.so`.
 * Runs the exact same DSP chain as live playback on a background worker thread.
 */
@Keep
object NativeOfflineExporter {
    val isAvailable: Boolean
        get() = NativeSpatialEngine.isLibraryLoaded

    external fun nativeGetProgress(): Float
    external fun nativeGetPhase(): Int
    external fun nativeGetLastError(): String?
    external fun nativeCancel()

    external fun nativeRenderFromFd(
        fd: Int,
        offset: Long,
        length: Long,
        kemarPath: String,
        hrtfPackPath: String,
        outputPath: String,
        presetId: String,
        presetName: String,
        hrtfPackName: String,
        appVersion: String,
        author: String,
        floatParams: FloatArray,
        intParams: IntArray,
        manualPathFlat: FloatArray?
    ): FloatArray?

    external fun nativeRenderToFile(
        pcmInput: FloatArray,
        srcSampleRate: Int,
        srcChannels: Int,
        kemarPath: String,
        hrtfPackPath: String,
        outputPath: String,
        presetId: String,
        presetName: String,
        hrtfPackName: String,
        appVersion: String,
        author: String,
        floatParams: FloatArray,
        intParams: IntArray,
        manualPathFlat: FloatArray?
    ): FloatArray?
}
