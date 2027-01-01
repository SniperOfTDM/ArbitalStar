// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#include "OboeAudioPlayer.h"
#include "export/OfflineExportEngine.h"
#include <android/asset_manager_jni.h>
#include <android/log.h>
#include <media/NdkMediaCodec.h>
#include <media/NdkMediaExtractor.h>
#include <media/NdkMediaFormat.h>
#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstring>
#include <exception>
#include <jni.h>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

#define JNI_LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "SpatialEngineBridge", __VA_ARGS__)
#define JNI_LOGI(...) __android_log_print(ANDROID_LOG_INFO, "SpatialEngineBridge", __VA_ARGS__)

namespace {
std::mutex gPlayerMutex;
std::shared_ptr<arbiter::OboeAudioPlayer> gAudioPlayer;
std::atomic<float> gExportProgress{0.0f};
std::atomic<int> gExportPhase{0}; // 0=idle, 1=decoding, 2=rendering, 3=writing
std::atomic<bool> gExportCancel{false};
std::mutex gExportErrorMutex;
std::string gExportLastError;

void setExportLastError(const std::string& msg) {
    std::lock_guard<std::mutex> lock(gExportErrorMutex);
    gExportLastError = msg;
}

std::shared_ptr<arbiter::OboeAudioPlayer> acquirePlayer() {
    std::lock_guard<std::mutex> lock(gPlayerMutex);
    return gAudioPlayer;
}

struct ScopedUtfChars {
    JNIEnv* env;
    jstring jstr;
    const char* chars;
    ScopedUtfChars(JNIEnv* e, jstring s) : env(e), jstr(s), chars(nullptr) {
        if (env && jstr) {
            chars = env->GetStringUTFChars(jstr, nullptr);
            if (env->ExceptionCheck()) {
                env->ExceptionClear();
                chars = nullptr;
            }
        }
    }
    ~ScopedUtfChars() {
        if (chars && env && jstr) {
            env->ReleaseStringUTFChars(jstr, chars);
        }
    }
    ScopedUtfChars(const ScopedUtfChars&) = delete;
    ScopedUtfChars& operator=(const ScopedUtfChars&) = delete;
};

bool clearPendingJniException(JNIEnv* env) {
    if (env && env->ExceptionCheck()) {
        env->ExceptionClear();
        return true;
    }
    return false;
}
} // namespace

#define JNI_TRY try {
#define JNI_CATCH_VOID(fn)                                                          \
    } catch (const std::exception& e) {                                             \
        JNI_LOGE("%s caught std::exception: %s", fn, e.what());                     \
    } catch (...) {                                                                 \
        JNI_LOGE("%s caught unknown C++ exception", fn);                            \
    }
#define JNI_CATCH_RET(fn, fallback)                                                 \
    } catch (const std::exception& e) {                                             \
        JNI_LOGE("%s caught std::exception: %s", fn, e.what());                     \
        return (fallback);                                                          \
    } catch (...) {                                                                 \
        JNI_LOGE("%s caught unknown C++ exception", fn);                            \
        return (fallback);                                                          \
    }

extern "C" {

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_create(JNIEnv*, jobject) {
    JNI_TRY
    std::lock_guard<std::mutex> lock(gPlayerMutex);
    if (!gAudioPlayer) {
        gAudioPlayer = std::make_shared<arbiter::OboeAudioPlayer>();
    }
    JNI_CATCH_VOID("create")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_destroy(JNIEnv*, jobject) {
    JNI_TRY
    std::shared_ptr<arbiter::OboeAudioPlayer> doomed;
    {
        std::lock_guard<std::mutex> lock(gPlayerMutex);
        doomed = std::move(gAudioPlayer);
    }
    doomed.reset();
    JNI_CATCH_VOID("destroy")
}

JNIEXPORT jboolean JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_initHrtfAssets(JNIEnv* env, jobject, jobject assetManager) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && assetManager) {
        AAssetManager* nativeMgr = AAssetManager_fromJava(env, assetManager);
        if (nativeMgr) {
            return player->initSpatialAssets(nativeMgr) ? JNI_TRUE : JNI_FALSE;
        }
    }
    return JNI_FALSE;
    JNI_CATCH_RET("initHrtfAssets", JNI_FALSE)
}

JNIEXPORT jboolean JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_loadAndStart(
        JNIEnv*, jobject, jint fd, jlong offset, jlong length, jlong startPositionMs, jboolean autoPlay) {
    JNI_TRY
    auto player = acquirePlayer();
    if (!player) return JNI_FALSE;
    return player->load(fd, offset, length, startPositionMs, autoPlay == JNI_TRUE) ? JNI_TRUE : JNI_FALSE;
    JNI_CATCH_RET("loadAndStart", JNI_FALSE)
}

JNIEXPORT jboolean JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_preloadNext(
        JNIEnv*, jobject, jint fd, jlong offset, jlong length) {
    JNI_TRY
    auto player = acquirePlayer();
    if (!player) return JNI_FALSE;
    return player->preloadNext(fd, offset, length) ? JNI_TRUE : JNI_FALSE;
    JNI_CATCH_RET("preloadNext", JNI_FALSE)
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_clearPreloadedNext(JNIEnv*, jobject) {
    JNI_TRY
    if (auto player = acquirePlayer()) player->clearPreloadedNext();
    JNI_CATCH_VOID("clearPreloadedNext")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setGaplessEnabled(JNIEnv*, jobject, jboolean enabled) {
    JNI_TRY
    if (auto player = acquirePlayer()) player->setGaplessEnabled(enabled == JNI_TRUE);
    JNI_CATCH_VOID("setGaplessEnabled")
}

JNIEXPORT jboolean JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_consumeGaplessTransition(JNIEnv*, jobject) {
    JNI_TRY
    auto player = acquirePlayer();
    return (player && player->consumeGaplessTransition()) ? JNI_TRUE : JNI_FALSE;
    JNI_CATCH_RET("consumeGaplessTransition", JNI_FALSE)
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_start(JNIEnv*, jobject) {
    JNI_TRY
    if (auto player = acquirePlayer()) player->start();
    JNI_CATCH_VOID("start")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_pause(JNIEnv*, jobject) {
    JNI_TRY
    if (auto player = acquirePlayer()) player->pause();
    JNI_CATCH_VOID("pause")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_stop(JNIEnv*, jobject) {
    JNI_TRY
    if (auto player = acquirePlayer()) player->stop();
    JNI_CATCH_VOID("stop")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_seekTo(JNIEnv*, jobject, jlong positionMs) {
    JNI_TRY
    if (auto player = acquirePlayer()) player->seekTo(positionMs);
    JNI_CATCH_VOID("seekTo")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setVolume(JNIEnv*, jobject, jfloat volume) {
    JNI_TRY
    if (auto player = acquirePlayer()) player->setVolume(volume);
    JNI_CATCH_VOID("setVolume")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setBalance(JNIEnv*, jobject, jfloat balance) {
    JNI_TRY
    if (auto player = acquirePlayer()) player->setBalance(balance);
    JNI_CATCH_VOID("setBalance")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setPlaybackSpeed(JNIEnv*, jobject, jfloat speed) {
    JNI_TRY
    if (auto player = acquirePlayer()) player->setPlaybackSpeed(speed);
    JNI_CATCH_VOID("setPlaybackSpeed")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setNormalizationEnabled(JNIEnv*, jobject, jboolean enabled) {
    JNI_TRY
    if (auto player = acquirePlayer()) player->setNormalizationEnabled(enabled == JNI_TRUE);
    JNI_CATCH_VOID("setNormalizationEnabled")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setAudioGlazeEnabled(JNIEnv*, jobject, jboolean enabled) {
    JNI_TRY
    if (auto player = acquirePlayer()) player->setAudioGlazeEnabled(enabled == JNI_TRUE);
    JNI_CATCH_VOID("setAudioGlazeEnabled")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setEqEnabled(JNIEnv*, jobject, jboolean enabled) {
    JNI_TRY
    if (auto player = acquirePlayer()) player->setEqEnabled(enabled == JNI_TRUE);
    JNI_CATCH_VOID("setEqEnabled")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setEqBandLevel(JNIEnv*, jobject, jint bandIndex, jfloat levelDb) {
    JNI_TRY
    if (auto player = acquirePlayer()) player->setEqBandLevel(bandIndex, levelDb);
    JNI_CATCH_VOID("setEqBandLevel")
}

JNIEXPORT jlong JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_getPositionMs(JNIEnv*, jobject) {
    JNI_TRY
    auto player = acquirePlayer();
    return player ? static_cast<jlong>(player->getCurrentPositionMs()) : 0L;
    JNI_CATCH_RET("getPositionMs", 0L)
}

JNIEXPORT jlong JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_getDurationMs(JNIEnv*, jobject) {
    JNI_TRY
    auto player = acquirePlayer();
    return player ? static_cast<jlong>(player->getDurationMs()) : 0L;
    JNI_CATCH_RET("getDurationMs", 0L)
}

JNIEXPORT jboolean JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_isPlaying(JNIEnv*, jobject) {
    JNI_TRY
    auto player = acquirePlayer();
    return (player && player->isPlaying()) ? JNI_TRUE : JNI_FALSE;
    JNI_CATCH_RET("isPlaying", JNI_FALSE)
}

JNIEXPORT jboolean JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_isTrackFinished(JNIEnv*, jobject) {
    JNI_TRY
    auto player = acquirePlayer();
    return (player && player->isTrackFinished()) ? JNI_TRUE : JNI_FALSE;
    JNI_CATCH_RET("isTrackFinished", JNI_FALSE)
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setSpatialPosition(JNIEnv*, jobject, jfloat x, jfloat y, jfloat z) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setPosition(x, y, z);
    }
    JNI_CATCH_VOID("setSpatialPosition")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setSpatialSphericalPosition(
        JNIEnv*, jobject, jfloat azimuthDeg, jfloat elevationDeg, jfloat distance) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setSphericalPosition(azimuthDeg, elevationDeg, distance);
    }
    JNI_CATCH_VOID("setSpatialSphericalPosition")
}

JNIEXPORT jfloatArray JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_getSpatialPosition(JNIEnv* env, jobject) {
    JNI_TRY
    jfloatArray result = env->NewFloatArray(3);
    if (clearPendingJniException(env) || !result) {
        return nullptr;
    }
    float pos[3] = {0.0f, 0.0f, -1.0f};
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->getPosition(pos[0], pos[1], pos[2]);
    }
    env->SetFloatArrayRegion(result, 0, 3, pos);
    if (clearPendingJniException(env)) {
        return nullptr;
    }
    return result;
    JNI_CATCH_RET("getSpatialPosition", nullptr)
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setSpatialEnabled(JNIEnv*, jobject, jboolean enabled) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setSpatializerEnabled(enabled == JNI_TRUE);
    }
    JNI_CATCH_VOID("setSpatialEnabled")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setEnhancedElevationEnabled(JNIEnv*, jobject, jboolean enhanced) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setEnhancedElevationEnabled(enhanced == JNI_TRUE);
    }
    JNI_CATCH_VOID("setEnhancedElevationEnabled")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setHrtfPinnaScale(JNIEnv*, jobject, jfloat scale) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setPinnaScale(scale);
    }
    JNI_CATCH_VOID("setHrtfPinnaScale")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setHrtfDataset(JNIEnv*, jobject, jint datasetIndex) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setHrtfDataset(datasetIndex);
    }
    JNI_CATCH_VOID("setHrtfDataset")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setWideStereoEnabled(JNIEnv*, jobject, jboolean enabled) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setWideStereoEnabled(enabled == JNI_TRUE);
    }
    JNI_CATCH_VOID("setWideStereoEnabled")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setRoomMode(JNIEnv*, jobject, jint roomMode) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setRoomMode(roomMode);
    }
    JNI_CATCH_VOID("setRoomMode")
}

JNIEXPORT jboolean JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_loadExternalHrtfFile(JNIEnv* env, jobject, jstring path) {
    JNI_TRY
    auto player = acquirePlayer();
    if (!player || !player->getSpatializerNode() || !path) {
        return JNI_FALSE;
    }
    ScopedUtfChars utf(env, path);
    if (!utf.chars) return JNI_FALSE;
    bool ok = player->getSpatializerNode()->loadExternalHrtfFile(utf.chars);
    return ok ? JNI_TRUE : JNI_FALSE;
    JNI_CATCH_RET("loadExternalHrtfFile", JNI_FALSE)
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_useBuiltInHrtf(JNIEnv*, jobject) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->useBuiltInHrtf();
    }
    JNI_CATCH_VOID("useBuiltInHrtf")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setStereoSpreadDeg(JNIEnv*, jobject, jfloat spreadDeg) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setStereoSpreadDeg(spreadDeg);
    }
    JNI_CATCH_VOID("setStereoSpreadDeg")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setRoomSize(JNIEnv*, jobject, jfloat sizeScale) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setRoomSize(sizeScale);
    }
    JNI_CATCH_VOID("setRoomSize")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setRoomDamping(JNIEnv*, jobject, jfloat dampingAlpha) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setRoomDamping(dampingAlpha);
    }
    JNI_CATCH_VOID("setRoomDamping")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setRoomPreset(JNIEnv*, jobject, jint presetIndex) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        int clamped = std::clamp(static_cast<int>(presetIndex), 0, 5);
        player->getSpatializerNode()->setRoomPreset(static_cast<arbiter::RoomPreset>(clamped));
    }
    JNI_CATCH_VOID("setRoomPreset")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setWallMaterial(JNIEnv*, jobject, jint materialIndex) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        int clamped = std::clamp(static_cast<int>(materialIndex), 0, 5);
        player->getSpatializerNode()->setWallMaterial(static_cast<arbiter::WallMaterial>(clamped));
    }
    JNI_CATCH_VOID("setWallMaterial")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setRoomRt60(JNIEnv*, jobject, jfloat rt60Seconds) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setRoomRt60(rt60Seconds);
    }
    JNI_CATCH_VOID("setRoomRt60")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setRoomSizeMeters(JNIEnv*, jobject, jfloat sizeMeters) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setRoomSizeMeters(sizeMeters);
    }
    JNI_CATCH_VOID("setRoomSizeMeters")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setRoomMixTimeMs(JNIEnv*, jobject, jfloat mixTimeMs) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setRoomMixTimeMs(mixTimeMs);
    }
    JNI_CATCH_VOID("setRoomMixTimeMs")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setRoomWallDamping3Band(
        JNIEnv*, jobject, jfloat low, jfloat mid, jfloat high) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setRoomWallDamping3Band(low, mid, high);
    }
    JNI_CATCH_VOID("setRoomWallDamping3Band")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setRoomDryWet(JNIEnv*, jobject, jfloat dryWetRatio) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setRoomDryWet(dryWetRatio);
    }
    JNI_CATCH_VOID("setRoomDryWet")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setRoomAirAbsorption(JNIEnv*, jobject, jfloat hfAirAbsorption) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setRoomAirAbsorption(hfAirAbsorption);
    }
    JNI_CATCH_VOID("setRoomAirAbsorption")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setRoomListenerOffset(
        JNIEnv*, jobject, jfloat offsetXNorm, jfloat offsetZNorm) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setRoomListenerOffset(offsetXNorm, offsetZNorm);
    }
    JNI_CATCH_VOID("setRoomListenerOffset")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setEarlyReflectionHrtfEnabled(JNIEnv*, jobject, jboolean enabled) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setEarlyReflectionHrtfEnabled(enabled == JNI_TRUE);
    }
    JNI_CATCH_VOID("setEarlyReflectionHrtfEnabled")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setHrirRepresentationMode(JNIEnv*, jobject, jint mode) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setHrirRepresentationMode(
            mode == 1 ? arbiter::HrirRepresentationMode::MinimumPhase : arbiter::HrirRepresentationMode::Raw);
    }
    JNI_CATCH_VOID("setHrirRepresentationMode")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setHrtfInterpolationMode(JNIEnv*, jobject, jint mode) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setHrtfInterpolationMode(
            mode == 1 ? arbiter::HrtfInterpolationMode::MagnitudeItdBarycentric : arbiter::HrtfInterpolationMode::ComplexBarycentric);
    }
    JNI_CATCH_VOID("setHrtfInterpolationMode")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setNearFieldEnabled(JNIEnv*, jobject, jboolean enabled) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setNearFieldEnabled(enabled == JNI_TRUE);
    }
    JNI_CATCH_VOID("setNearFieldEnabled")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setPinnaNotchEnabled(JNIEnv*, jobject, jboolean enabled) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setPinnaNotchEnabled(enabled == JNI_TRUE);
    }
    JNI_CATCH_VOID("setPinnaNotchEnabled")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setElevationEqEnabled(JNIEnv*, jobject, jboolean enabled) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setElevationEqEnabled(enabled == JNI_TRUE);
    }
    JNI_CATCH_VOID("setElevationEqEnabled")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setFrontBackEqEnabled(JNIEnv*, jobject, jboolean enabled) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setFrontBackEqEnabled(enabled == JNI_TRUE);
    }
    JNI_CATCH_VOID("setFrontBackEqEnabled")
}

JNIEXPORT jfloatArray JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_auditExternalHrtfPack(JNIEnv* env, jobject, jstring path) {
    JNI_TRY
    constexpr jsize kLen = 14;
    jfloatArray result = env->NewFloatArray(kLen);
    if (clearPendingJniException(env) || !result) return nullptr;
    float out[kLen] = {0.0f};
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode() && path) {
        ScopedUtfChars utf(env, path);
        arbiter::HrtfPackAuditReport rep;
        if (utf.chars && player->getSpatializerNode()->auditExternalHrtfPack(utf.chars, rep)) {
            out[0] = rep.valid ? 1.0f : 0.0f;
            out[1] = rep.dfEqMaxDevDb;
            out[2] = rep.dfEqMeanDevDb;
            out[3] = rep.dfEqPass ? 1.0f : 0.0f;
            out[4] = rep.meanItdUs;
            out[5] = rep.maxItdUs;
            out[6] = rep.refMaxItdUs;
            out[7] = rep.itdPass ? 1.0f : 0.0f;
            out[8] = rep.meanIldDb;
            out[9] = rep.maxIldDb;
            out[10] = rep.refMaxIldDb;
            out[11] = rep.ildPass ? 1.0f : 0.0f;
            out[12] = rep.centroidHighElHz - rep.centroidLowElHz;
            out[13] = rep.elevationPass ? 1.0f : 0.0f;
        }
    }
    env->SetFloatArrayRegion(result, 0, kLen, out);
    if (clearPendingJniException(env)) return nullptr;
    return result;
    JNI_CATCH_RET("auditExternalHrtfPack", nullptr)
}

JNIEXPORT jboolean JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_normalizeActiveHrtfDiffuseFieldEq(JNIEnv*, jobject) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        return player->getSpatializerNode()->normalizeActiveHrtfDiffuseFieldEq() ? JNI_TRUE : JNI_FALSE;
    }
    return JNI_FALSE;
    JNI_CATCH_RET("normalizeActiveHrtfDiffuseFieldEq", JNI_FALSE)
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setPhysicalDistanceRolloffEnabled(JNIEnv*, jobject, jboolean enabled) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setPhysicalDistanceRolloffEnabled(enabled == JNI_TRUE);
    }
    JNI_CATCH_VOID("setPhysicalDistanceRolloffEnabled")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setDistanceRolloffExponent(JNIEnv*, jobject, jfloat exponent) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setDistanceRolloffExponent(exponent);
    }
    JNI_CATCH_VOID("setDistanceRolloffExponent")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setDopplerEnabled(JNIEnv*, jobject, jboolean enabled) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setDopplerEnabled(enabled == JNI_TRUE);
    }
    JNI_CATCH_VOID("setDopplerEnabled")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setBassAnchorEnabled(JNIEnv*, jobject, jboolean enabled) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setBassAnchorEnabled(enabled == JNI_TRUE);
    }
    JNI_CATCH_VOID("setBassAnchorEnabled")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_notifyOutputDeviceType(JNIEnv*, jobject, jint type) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->notifyOutputDeviceType(type);
    }
    JNI_CATCH_VOID("notifyOutputDeviceType")
}

JNIEXPORT jfloatArray JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_getVisualizationMetrics(JNIEnv* env, jobject) {
    JNI_TRY
    jfloatArray result = env->NewFloatArray(5);
    if (clearPendingJniException(env) || !result) {
        return nullptr;
    }
    float metrics[5] = {0.0f, 0.0f, -1.0f, 0.0f, 0.0f};
    auto player = acquirePlayer();
    if (player) {
        if (auto* node = player->getSpatializerNode()) {
            node->getPosition(metrics[0], metrics[1], metrics[2]);
        }
        player->getOutputRms(metrics[3], metrics[4]);
    }
    env->SetFloatArrayRegion(result, 0, 5, metrics);
    if (clearPendingJniException(env)) {
        return nullptr;
    }
    return result;
    JNI_CATCH_RET("getVisualizationMetrics", nullptr)
}

JNIEXPORT jfloatArray JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_getDspTelemetry(JNIEnv* env, jobject) {
    JNI_TRY
    constexpr jsize kTelemetryLen = 26;
    jfloatArray result = env->NewFloatArray(kTelemetryLen);
    if (clearPendingJniException(env) || !result) {
        return nullptr;
    }
    float out[kTelemetryLen] = {0.0f};
    auto player = acquirePlayer();
    if (player) {
        auto t = player->getDspTelemetry();
        out[0] = t.cbP50Us;
        out[1] = t.cbP95Us;
        out[2] = t.cbP99Us;
        out[3] = t.cbP999Us;
        out[4] = t.cbMaxUs;
        out[5] = static_cast<float>(t.cbOverruns);
        out[6] = static_cast<float>(t.hrirTotalRefreshes);
        out[7] = static_cast<float>(t.hrirAudioThreadRefreshes);
        out[8] = static_cast<float>(t.hrirWorkerRefreshes);
        out[9] = t.hrirCrossfadeActivePct;
        out[10] = static_cast<float>(t.hrirActiveIrLength);
        out[11] = static_cast<float>(t.hrirRefreshSource);
        out[12] = t.streamLatencyMs;
        out[13] = static_cast<float>(t.xRunCount);
        out[14] = static_cast<float>(t.streamSampleRate);
        out[15] = static_cast<float>(t.framesPerCallback);
        out[16] = static_cast<float>(t.bufferSizeFrames);
        out[17] = t.headSensorAgeMs;
        out[18] = t.headLatencyMs;
        out[19] = t.headPredictionOffsetMs;
        out[20] = t.headPredictionHorizonMs;
        out[21] = t.headPredictionActive ? 1.0f : 0.0f;
        out[22] = t.headMagnetometerCorrectionDeg;
        out[23] = t.loudnessIntegratedLufs;
        out[24] = t.loudnessTruePeakDbtp;
        out[25] = t.loudnessLraLu;
    }
    env->SetFloatArrayRegion(result, 0, kTelemetryLen, out);
    if (clearPendingJniException(env)) {
        return nullptr;
    }
    return result;
    JNI_CATCH_RET("getDspTelemetry", nullptr)
}

JNIEXPORT jlong JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_getOutputLatencyNs(JNIEnv*, jobject) {
    JNI_TRY
    auto player = acquirePlayer();
    return player ? static_cast<jlong>(player->getOutputLatencyNs()) : 0L;
    JNI_CATCH_RET("getOutputLatencyNs", 0L)
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setNativeOutputSampleRate(JNIEnv*, jobject, jint sampleRate) {
    JNI_TRY
    if (auto player = acquirePlayer()) player->setNativeOutputSampleRate(sampleRate);
    JNI_CATCH_VOID("setNativeOutputSampleRate")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setHeadTrackingEnabled(JNIEnv*, jobject, jboolean enabled) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setHeadTrackingEnabled(enabled == JNI_TRUE);
    }
    JNI_CATCH_VOID("setHeadTrackingEnabled")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setHeadTrackingAnchor(
        JNIEnv*, jobject, jfloat anchorAzDeg, jfloat anchorElDeg, jfloat distanceM) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setHeadTrackingAnchor(anchorAzDeg, anchorElDeg, distanceM);
    }
    JNI_CATCH_VOID("setHeadTrackingAnchor")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_submitHeadQuaternion(
        JNIEnv*, jobject, jfloat qx, jfloat qy, jfloat qz, jfloat qw, jlong timestampNs) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->submitHeadQuaternion(qx, qy, qz, qw, static_cast<int64_t>(timestampNs));
    }
    JNI_CATCH_VOID("submitHeadQuaternion")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_recenterHeadTracking(JNIEnv*, jobject) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->recenterHeadTracking();
    }
    JNI_CATCH_VOID("recenterHeadTracking")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setMagnetometerDriftCorrectionEnabled(JNIEnv*, jobject, jboolean enabled) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setMagnetometerDriftCorrectionEnabled(enabled == JNI_TRUE);
    }
    JNI_CATCH_VOID("setMagnetometerDriftCorrectionEnabled")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_submitMagnetometerQuaternion(
        JNIEnv*, jobject, jfloat qx, jfloat qy, jfloat qz, jfloat qw, jlong timestampNs) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->submitMagnetometerQuaternion(qx, qy, qz, qw, static_cast<int64_t>(timestampNs));
    }
    JNI_CATCH_VOID("submitMagnetometerQuaternion")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setSensorAgeHorizonCapEnabled(JNIEnv*, jobject, jboolean enabled) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setSensorAgeHorizonCapEnabled(enabled == JNI_TRUE);
    }
    JNI_CATCH_VOID("setSensorAgeHorizonCapEnabled")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setTargetLufs(JNIEnv*, jobject, jfloat targetLufs) {
    JNI_TRY
    if (auto player = acquirePlayer()) player->setTargetLufs(targetLufs);
    JNI_CATCH_VOID("setTargetLufs")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setDynamicLoudnessEnabled(JNIEnv*, jobject, jboolean enabled) {
    JNI_TRY
    if (auto player = acquirePlayer()) player->setDynamicLoudnessEnabled(enabled == JNI_TRUE);
    JNI_CATCH_VOID("setDynamicLoudnessEnabled")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setDynamicEqEnabled(JNIEnv*, jobject, jboolean enabled) {
    JNI_TRY
    if (auto player = acquirePlayer()) player->setDynamicEqEnabled(enabled == JNI_TRUE);
    JNI_CATCH_VOID("setDynamicEqEnabled")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setDynamicEqParams(
        JNIEnv*, jobject, jfloat freqHz, jfloat thresholdDb, jfloat ratio, jfloat attackMs, jfloat releaseMs, jfloat q) {
    JNI_TRY
    if (auto player = acquirePlayer()) {
        player->setDynamicEqParams(freqHz, thresholdDb, ratio, attackMs, releaseMs, q);
    }
    JNI_CATCH_VOID("setDynamicEqParams")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setVarispeedMode(JNIEnv*, jobject, jint mode) {
    JNI_TRY
    if (auto player = acquirePlayer()) player->setVarispeedMode(mode);
    JNI_CATCH_VOID("setVarispeedMode")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setGaplessCrossfadeMs(JNIEnv*, jobject, jfloat crossfadeMs) {
    JNI_TRY
    if (auto player = acquirePlayer()) player->setGaplessCrossfadeMs(crossfadeMs);
    JNI_CATCH_VOID("setGaplessCrossfadeMs")
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setDatasetCrossfadeLongEnabled(JNIEnv*, jobject, jboolean enabled) {
    JNI_TRY
    auto player = acquirePlayer();
    if (player && player->getSpatializerNode()) {
        player->getSpatializerNode()->setDatasetCrossfadeLongEnabled(enabled == JNI_TRUE);
    }
    JNI_CATCH_VOID("setDatasetCrossfadeLongEnabled")
}

// --- Q8 Stage 1 / v1.7.1: Offline 8D Spatial Export JNI Bridge (same C++20 DSP library as live) ---

} // extern "C"

namespace {

bool decodeAudioFromFdNative(int fd,
                             int64_t offset,
                             int64_t length,
                             int trimStartMs,
                             int trimEndMs,
                             arbiter::DecodedAudioBuffer& out,
                             std::string& errOut) {
    out.samples.clear();
    out.sampleRate = 48000;
    out.channels = 2;

    if (fd < 0) {
        errOut = "Could not open source audio file descriptor.";
        return false;
    }

    AMediaExtractor* extractor = AMediaExtractor_new();
    AMediaCodec* codec = nullptr;
    AMediaFormat* trackFormat = nullptr;

    auto cleanup = [&]() {
        if (codec) {
            AMediaCodec_stop(codec);
            AMediaCodec_delete(codec);
            codec = nullptr;
        }
        if (trackFormat) {
            AMediaFormat_delete(trackFormat);
            trackFormat = nullptr;
        }
        if (extractor) {
            AMediaExtractor_delete(extractor);
            extractor = nullptr;
        }
    };

    if (!extractor) {
        errOut = "Failed to initialize native media extractor.";
        return false;
    }

    const off64_t effOffset = (offset >= 0) ? static_cast<off64_t>(offset) : 0;
    const off64_t effLen = (length > 0) ? static_cast<off64_t>(length) : static_cast<off64_t>(0x7fffffffffffffffLL);
    if (AMediaExtractor_setDataSourceFd(extractor, fd, effOffset, effLen) != AMEDIA_OK) {
        errOut = "Could not read source audio container.";
        cleanup();
        return false;
    }

    int audioTrackIdx = -1;
    const size_t numTracks = AMediaExtractor_getTrackCount(extractor);
    for (size_t i = 0; i < numTracks; ++i) {
        AMediaFormat* fmt = AMediaExtractor_getTrackFormat(extractor, i);
        if (!fmt) continue;
        const char* mime = nullptr;
        if (AMediaFormat_getString(fmt, AMEDIAFORMAT_KEY_MIME, &mime) && mime != nullptr) {
            if (std::strncmp(mime, "audio/", 6) == 0) {
                audioTrackIdx = static_cast<int>(i);
                trackFormat = fmt;
                break;
            }
        }
        AMediaFormat_delete(fmt);
    }

    if (audioTrackIdx < 0 || !trackFormat) {
        errOut = "No audio track found in source file.";
        cleanup();
        return false;
    }

    AMediaExtractor_selectTrack(extractor, static_cast<size_t>(audioTrackIdx));

    const char* mime = nullptr;
    if (!AMediaFormat_getString(trackFormat, AMEDIAFORMAT_KEY_MIME, &mime) || !mime) {
        errOut = "Missing audio codec MIME type.";
        cleanup();
        return false;
    }

    int32_t sampleRate = 48000;
    int32_t rawChannels = 2;
    int32_t pcmEncoding = 2; // ENCODING_PCM_16BIT
    int64_t durationUs = 0;
    AMediaFormat_getInt32(trackFormat, AMEDIAFORMAT_KEY_SAMPLE_RATE, &sampleRate);
    AMediaFormat_getInt32(trackFormat, AMEDIAFORMAT_KEY_CHANNEL_COUNT, &rawChannels);
    AMediaFormat_getInt32(trackFormat, "pcm-encoding", &pcmEncoding);
    AMediaFormat_getInt64(trackFormat, AMEDIAFORMAT_KEY_DURATION, &durationUs);
    if (sampleRate <= 0) sampleRate = 48000;
    if (rawChannels <= 0) rawChannels = 2;

    // Stop early if user trimmed the track (with 350 ms safety margin; exact sample trim still runs in OfflineExportEngine)
    const int64_t stopAfterUs = (trimEndMs > trimStartMs && trimEndMs > 0)
        ? (static_cast<int64_t>(trimEndMs) * 1000LL + 350000LL)
        : -1LL;

    codec = AMediaCodec_createDecoderByType(mime);
    if (!codec) {
        errOut = std::string("No audio decoder available on this device for ") + mime + ".";
        cleanup();
        return false;
    }
    if (AMediaCodec_configure(codec, trackFormat, nullptr, nullptr, 0) != AMEDIA_OK ||
        AMediaCodec_start(codec) != AMEDIA_OK) {
        errOut = std::string("Audio decoder failed to start for ") + mime + ".";
        cleanup();
        return false;
    }

    const int outCh = (rawChannels == 1) ? 1 : 2;
    // Safety cap: 48M floats (~192 MB native) covers >8 min stereo @ 48 kHz or >4 min @ 96 kHz without risking OOM crash
    constexpr size_t kMaxNativeSamples = 48ULL * 1024ULL * 1024ULL;
    try {
        if (durationUs > 0) {
            const double estSec = (stopAfterUs > 0)
                ? std::min(static_cast<double>(durationUs), static_cast<double>(stopAfterUs)) / 1e6
                : static_cast<double>(durationUs) / 1e6;
            const size_t estSamples = static_cast<size_t>(std::max(0.0, estSec * sampleRate * outCh));
            if (estSamples > 0 && estSamples < kMaxNativeSamples) {
                out.samples.reserve(estSamples + 16384);
            }
        }
    } catch (const std::bad_alloc&) {
        errOut = "Track is too long for available memory. Try trimming the track range first.";
        cleanup();
        return false;
    }

    auto readSample = [](const uint8_t* ptr, int sampleIndex, int enc) -> float {
        switch (enc) {
            case 4: { // ENCODING_PCM_FLOAT
                float v = 0.0f;
                std::memcpy(&v, ptr + sampleIndex * 4, 4);
                return std::isfinite(v) ? v : 0.0f;
            }
            case 21: { // ENCODING_PCM_24BIT_PACKED
                const uint8_t* p = ptr + sampleIndex * 3;
                uint32_t u = (static_cast<uint32_t>(p[0]) << 8) |
                             (static_cast<uint32_t>(p[1]) << 16) |
                             (static_cast<uint32_t>(p[2]) << 24);
                return static_cast<float>(static_cast<int32_t>(u) >> 8) / 8388608.0f;
            }
            case 22: { // ENCODING_PCM_32BIT
                int32_t s = 0;
                std::memcpy(&s, ptr + sampleIndex * 4, 4);
                return static_cast<float>(s) / 2147483648.0f;
            }
            default: { // ENCODING_PCM_16BIT
                int16_t s = 0;
                std::memcpy(&s, ptr + sampleIndex * 2, 2);
                return static_cast<float>(s) / 32768.0f;
            }
        }
    };

    bool inputDone = false;
    bool extractorExhausted = false;
    bool outputDone = false;
    int consecutiveErrors = 0;
    int postEosNoOutputCount = 0;
    int totalNoProgressCount = 0;
    int64_t lastPtsUs = 0;
    constexpr int kMaxConsecutiveErrors = 24;
    constexpr int kMaxPostEosWaits = 120; // ~600 ms after input EOS with no output -> break cleanly (prevents 6% hang!)
    constexpr int kMaxStallWaits = 600;   // ~3 s of zero codec output -> abort cleanly

    while (!outputDone) {
        if (gExportCancel.load(std::memory_order_acquire)) {
            errOut = "Export cancelled.";
            cleanup();
            return false;
        }

        if (!inputDone) {
            const ssize_t inIdx = AMediaCodec_dequeueInputBuffer(codec, 5000);
            if (inIdx >= 0) {
                size_t bufSize = 0;
                uint8_t* buf = AMediaCodec_getInputBuffer(codec, static_cast<size_t>(inIdx), &bufSize);
                if (!buf || bufSize == 0) {
                    if (++consecutiveErrors >= kMaxConsecutiveErrors) {
                        errOut = "Audio decoder input buffer error.";
                        cleanup();
                        return false;
                    }
                } else if (extractorExhausted) {
                    AMediaCodec_queueInputBuffer(codec, static_cast<size_t>(inIdx), 0, 0, 0, AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM);
                    inputDone = true;
                } else {
                    const ssize_t sampleSize = AMediaExtractor_readSampleData(extractor, buf, bufSize);
                    if (sampleSize < 0) {
                        AMediaCodec_queueInputBuffer(codec, static_cast<size_t>(inIdx), 0, 0, 0, AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM);
                        inputDone = true;
                    } else {
                        int64_t ptsUs = AMediaExtractor_getSampleTime(extractor);
                        if (ptsUs < 0) ptsUs = lastPtsUs;
                        const bool hitTrimEnd = (stopAfterUs > 0 && ptsUs > stopAfterUs);
                        const uint32_t qFlags = hitTrimEnd ? AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM : 0u;
                        const size_t qSize = hitTrimEnd ? 0u : static_cast<size_t>(sampleSize);
                        const media_status_t qStatus = AMediaCodec_queueInputBuffer(
                            codec, static_cast<size_t>(inIdx), 0, qSize, static_cast<uint64_t>(ptsUs), qFlags
                        );
                        if (qStatus != AMEDIA_OK) {
                            if (++consecutiveErrors >= kMaxConsecutiveErrors) {
                                errOut = "Audio decoder rejected input stream.";
                                cleanup();
                                return false;
                            }
                        } else {
                            consecutiveErrors = 0;
                            if (hitTrimEnd) {
                                inputDone = true;
                            } else if (!AMediaExtractor_advance(extractor)) {
                                // Some Android extractors return false on advance() at EOF before readSampleData returns -1
                                extractorExhausted = true;
                            }
                        }
                    }
                }
            } else if (inIdx != AMEDIACODEC_INFO_TRY_AGAIN_LATER) {
                if (++consecutiveErrors >= kMaxConsecutiveErrors) {
                    errOut = "Audio decoder stalled while reading input.";
                    cleanup();
                    return false;
                }
            }
        }

        AMediaCodecBufferInfo info{};
        const ssize_t outIdx = AMediaCodec_dequeueOutputBuffer(codec, &info, 5000);
        if (outIdx == AMEDIACODEC_INFO_OUTPUT_FORMAT_CHANGED) {
            AMediaFormat* outFmt = AMediaCodec_getOutputFormat(codec);
            if (outFmt) {
                int32_t newSr = sampleRate;
                int32_t newCh = rawChannels;
                int32_t newEnc = pcmEncoding;
                if (AMediaFormat_getInt32(outFmt, AMEDIAFORMAT_KEY_SAMPLE_RATE, &newSr) && newSr > 0) sampleRate = newSr;
                if (AMediaFormat_getInt32(outFmt, AMEDIAFORMAT_KEY_CHANNEL_COUNT, &newCh) && newCh > 0) rawChannels = newCh;
                if (AMediaFormat_getInt32(outFmt, "pcm-encoding", &newEnc) && newEnc > 0) pcmEncoding = newEnc;
                AMediaFormat_delete(outFmt);
            }
            totalNoProgressCount = 0;
        } else if (outIdx >= 0) {
            consecutiveErrors = 0;
            postEosNoOutputCount = 0;
            totalNoProgressCount = 0;

            if (info.size > 0) {
                size_t bufSize = 0;
                uint8_t* buf = AMediaCodec_getOutputBuffer(codec, static_cast<size_t>(outIdx), &bufSize);
                if (buf && info.offset >= 0 &&
                    static_cast<size_t>(info.offset) + static_cast<size_t>(info.size) <= bufSize) {
                    const uint8_t* raw = buf + info.offset;
                    const int bytesPerSample = (pcmEncoding == 4 || pcmEncoding == 22) ? 4
                                             : (pcmEncoding == 21 ? 3 : 2);
                    const int ch = std::max(1, rawChannels);
                    const int numFrames = (info.size / bytesPerSample) / ch;
                    const int targetCh = (outCh == 1 && ch == 1) ? 1 : 2;
                    const size_t needed = out.samples.size() + static_cast<size_t>(numFrames) * static_cast<size_t>(targetCh);
                    if (needed > kMaxNativeSamples) {
                        AMediaCodec_releaseOutputBuffer(codec, static_cast<size_t>(outIdx), false);
                        errOut = "Track exceeds maximum offline render length (~8 min stereo). Use Trim Range in Custom Render to export a section.";
                        cleanup();
                        return false;
                    }
                    try {
                        const size_t basePos = out.samples.size();
                        out.samples.resize(needed);
                        if (targetCh == 1) {
                            for (int i = 0; i < numFrames; ++i) {
                                out.samples[basePos + static_cast<size_t>(i)] = readSample(raw, i, pcmEncoding);
                            }
                        } else if (ch == 1) {
                            for (int i = 0; i < numFrames; ++i) {
                                const float s = readSample(raw, i, pcmEncoding);
                                out.samples[basePos + static_cast<size_t>(i) * 2] = s;
                                out.samples[basePos + static_cast<size_t>(i) * 2 + 1] = s;
                            }
                        } else {
                            for (int i = 0; i < numFrames; ++i) {
                                out.samples[basePos + static_cast<size_t>(i) * 2] = readSample(raw, i * ch, pcmEncoding);
                                out.samples[basePos + static_cast<size_t>(i) * 2 + 1] = readSample(raw, i * ch + 1, pcmEncoding);
                            }
                        }
                    } catch (const std::bad_alloc&) {
                        AMediaCodec_releaseOutputBuffer(codec, static_cast<size_t>(outIdx), false);
                        errOut = "Not enough device memory to decode this track. Close other apps or trim the track range.";
                        cleanup();
                        return false;
                    }
                }
            }

            if (info.presentationTimeUs > lastPtsUs) {
                lastPtsUs = info.presentationTimeUs;
            }
            const int64_t denomUs = (stopAfterUs > 0 && durationUs > 0)
                ? std::min(durationUs, stopAfterUs)
                : durationUs;
            if (denomUs > 0) {
                const float frac = std::clamp(static_cast<float>(lastPtsUs) / static_cast<float>(denomUs), 0.0f, 1.0f);
                gExportProgress.store(0.02f + 0.20f * frac, std::memory_order_relaxed);
            } else {
                // Smooth asymptotic progress if container lacks duration metadata
                const float estSec = static_cast<float>(out.samples.size() / static_cast<size_t>(outCh)) / static_cast<float>(sampleRate);
                const float frac = estSec / (estSec + 60.0f);
                gExportProgress.store(0.02f + 0.18f * frac, std::memory_order_relaxed);
            }

            AMediaCodec_releaseOutputBuffer(codec, static_cast<size_t>(outIdx), false);
            if ((info.flags & AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM) != 0) {
                outputDone = true;
            } else if (stopAfterUs > 0 && lastPtsUs >= stopAfterUs) {
                outputDone = true;
            }
        } else if (outIdx == AMEDIACODEC_INFO_TRY_AGAIN_LATER) {
            if (inputDone) {
                if (++postEosNoOutputCount >= kMaxPostEosWaits) {
                    // Decoder already received EOS and produced no further frames for 600 ms -> finish cleanly
                    JNI_LOGI("decodeAudioFromFdNative: post-EOS drain completed cleanly (%zu samples)", out.samples.size());
                    outputDone = true;
                }
            } else {
                if (++totalNoProgressCount >= kMaxStallWaits) {
                    errOut = "Audio decoder timed out while reading this file.";
                    cleanup();
                    return false;
                }
            }
        } else if (outIdx != AMEDIACODEC_INFO_OUTPUT_BUFFERS_CHANGED) {
            if (++consecutiveErrors >= kMaxConsecutiveErrors) {
                errOut = "Audio decoder encountered an unrecoverable stream error.";
                cleanup();
                return false;
            }
        }
    }

    cleanup();
    if (out.samples.empty()) {
        errOut = "Decoded audio track was empty.";
        return false;
    }
    out.sampleRate = sampleRate;
    out.channels = (rawChannels == 1) ? 1 : 2;
    gExportProgress.store(0.22f, std::memory_order_relaxed);
    return true;
}

arbiter::OfflineExportConfig unpackExportConfig(
        JNIEnv* env,
        const ScopedUtfChars& kemarStr,
        const ScopedUtfChars& hrtfPathStr,
        const ScopedUtfChars& presetIdStr,
        const ScopedUtfChars& presetNameStr,
        const ScopedUtfChars& hrtfNameStr,
        const ScopedUtfChars& versionStr,
        const ScopedUtfChars& authorStr,
        jfloatArray floatParamsJ,
        jintArray intParamsJ,
        jfloatArray manualPathFlatJ) {
    const jsize fLen = env->GetArrayLength(floatParamsJ);
    std::vector<float> fp(static_cast<size_t>(std::max<jsize>(32, fLen)), 0.0f);
    if (fLen > 0) env->GetFloatArrayRegion(floatParamsJ, 0, fLen, fp.data());

    const jsize iLen = env->GetArrayLength(intParamsJ);
    std::vector<int32_t> ip(static_cast<size_t>(std::max<jsize>(34, iLen)), 0);
    if (iLen > 0) env->GetIntArrayRegion(intParamsJ, 0, iLen, ip.data());

    arbiter::OfflineExportConfig cfg;
    cfg.presetId = presetIdStr.chars ? presetIdStr.chars : "studio";
    cfg.presetName = presetNameStr.chars ? presetNameStr.chars : "Studio";
    cfg.hrtfPackName = hrtfNameStr.chars ? hrtfNameStr.chars : "MIT KEMAR (DF-EQ)";
    if (hrtfPathStr.chars && hrtfPathStr.chars[0] != '\0') {
        cfg.hrtfPackPath = hrtfPathStr.chars;
        cfg.hrtfPackCrc = arbiter::OfflineExportEngine::computeFileCrc32(cfg.hrtfPackPath);
    } else if (kemarStr.chars) {
        cfg.hrtfPackCrc = arbiter::OfflineExportEngine::computeFileCrc32(kemarStr.chars);
    }
    cfg.metadata = arbiter::ExportAttributionMetadata::makeDefault(
        versionStr.chars ? versionStr.chars : "1.7.1-export",
        authorStr.chars ? authorStr.chars : "SniperOfTDM"
    );

    cfg.initialAzimuthDeg = fp[0];
    cfg.initialElevationDeg = fp[1];
    cfg.initialDistanceM = fp[2] > 0.05f ? fp[2] : 1.5f;
    cfg.stereoSpreadDeg = fp[3];
    cfg.pinnaScale = fp[4] > 0.5f ? fp[4] : 1.0f;
    cfg.roomParams.rt60Seconds = fp[5];
    cfg.roomParams.roomSizeMeters = fp[6];
    cfg.roomParams.mixTimeMs = fp[7];
    cfg.roomParams.wallDampingLow = fp[8];
    cfg.roomParams.wallDampingMid = fp[9];
    cfg.roomParams.wallDampingHigh = fp[10];
    cfg.roomParams.dryWetRatio = fp[11];
    cfg.roomParams.hfAirAbsorption = fp[12];
    cfg.roomParams.listenerOffsetX = fp[13];
    cfg.distanceRolloffExp = fp[14] > 0.1f ? fp[14] : 1.0f;
    cfg.audioBalance = fp[15];
    cfg.targetLufs = fp[16];
    cfg.motionSpeedDegPerSec = fp[17];
    cfg.elevationBobAmpDeg = fp[18];
    cfg.manualPathDurationSec = fp[19] > 0.1f ? fp[19] : 10.0f;
    cfg.playbackSpeed = fp[20] > 0.1f ? fp[20] : 1.0f;
    cfg.pitchSemitones = fp[21];
    cfg.roomTailSeconds = fp[22];
    for (int b = 0; b < 5; ++b) {
        cfg.eqBandGainsDb[b] = fp[23 + b];
    }

    cfg.spatializerEnabled = ip[0] != 0;
    cfg.enhancedElevation = ip[1] != 0;
    cfg.bassAnchor = ip[2] != 0;
    cfg.audioGlaze = ip[3] != 0;
    cfg.roomEnabled = ip[4] != 0;
    cfg.roomMode = ip[5];
    cfg.roomParams.earlyReflectionHrtf = ip[6] != 0;
    cfg.hrirRepMode = ip[7];
    cfg.hrtfInterpMode = ip[8];
    cfg.nearFieldEnabled = ip[9] != 0;
    cfg.pinnaNotchEnabled = ip[10] != 0;
    cfg.elevationEqEnabled = ip[11] != 0;
    cfg.frontBackEqEnabled = ip[12] != 0;
    cfg.physicalDistanceRolloff = ip[13] != 0;
    cfg.dopplerEnabled = ip[14] != 0;
    cfg.normalizeDiffuseFieldEq = ip[15] != 0;
    cfg.eqEnabled = ip[16] != 0;
    cfg.dynamicLoudnessEnabled = ip[17] != 0;
    cfg.dynamicEqEnabled = ip[18] != 0;
    cfg.lufsNormalizationEnabled = ip[19] != 0;
    cfg.limiterEnabled = ip[20] != 0;
    cfg.motionPath = static_cast<arbiter::ExportMotionPath>(ip[21]);
    cfg.motionCounterClockwise = ip[22] != 0;
    cfg.manualPathLoop = ip[23] != 0;
    cfg.pitchLockedWsola = ip[24] != 0;
    cfg.formantPreserve = ip[25] != 0;
    cfg.monoTo3dEnabled = ip[26] != 0;
    cfg.outputSampleRate = ip[27] > 0 ? ip[27] : 48000;
    cfg.outputFormat = static_cast<arbiter::ExportAudioFormat>(ip[28]);
    cfg.bitrateKbps = ip[29] > 0 ? ip[29] : 256;
    cfg.trimStartMs = ip[30];
    cfg.trimEndMs = ip[31];
    cfg.fadeInMs = (iLen > 32) ? ip[32] : 0;
    cfg.fadeOutMs = (iLen > 33) ? ip[33] : 0;

    if (manualPathFlatJ) {
        const jsize mLen = env->GetArrayLength(manualPathFlatJ);
        if (mLen >= 3) {
            std::vector<float> mp(static_cast<size_t>(mLen));
            env->GetFloatArrayRegion(manualPathFlatJ, 0, mLen, mp.data());
            for (jsize idx = 0; idx + 2 < mLen; idx += 3) {
                cfg.manualPathPoints.push_back({mp[idx], mp[idx + 1], mp[idx + 2]});
            }
        }
    }
    return cfg;
}

} // namespace

extern "C" {

JNIEXPORT jfloat JNICALL
Java_com_sniperoftdm_arbitalstar_export_NativeOfflineExporter_nativeGetProgress(JNIEnv*, jobject) {
    return gExportProgress.load(std::memory_order_relaxed);
}

JNIEXPORT jint JNICALL
Java_com_sniperoftdm_arbitalstar_export_NativeOfflineExporter_nativeGetPhase(JNIEnv*, jobject) {
    return gExportPhase.load(std::memory_order_relaxed);
}

JNIEXPORT jstring JNICALL
Java_com_sniperoftdm_arbitalstar_export_NativeOfflineExporter_nativeGetLastError(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(gExportErrorMutex);
    return env->NewStringUTF(gExportLastError.c_str());
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_export_NativeOfflineExporter_nativeCancel(JNIEnv*, jobject) {
    gExportCancel.store(true, std::memory_order_release);
}

JNIEXPORT jfloatArray JNICALL
Java_com_sniperoftdm_arbitalstar_export_NativeOfflineExporter_nativeRenderFromFd(
        JNIEnv* env, jobject,
        jint fd, jlong offset, jlong length,
        jstring kemarPathJ, jstring hrtfPackPathJ, jstring outputPathJ,
        jstring presetIdJ, jstring presetNameJ, jstring hrtfPackNameJ,
        jstring appVersionJ, jstring authorJ,
        jfloatArray floatParamsJ, jintArray intParamsJ, jfloatArray manualPathFlatJ) {
    JNI_TRY
    gExportProgress.store(0.02f, std::memory_order_relaxed);
    gExportPhase.store(1, std::memory_order_relaxed);
    gExportCancel.store(false, std::memory_order_release);
    setExportLastError("");

    jfloatArray outArr = env->NewFloatArray(6);
    float resultVec[6] = {0.0f, 0.0f, 48000.0f, -70.0f, -120.0f, 0.0f};
    if (!outArr || !kemarPathJ || !outputPathJ || !floatParamsJ || !intParamsJ) {
        setExportLastError("Invalid export parameters.");
        if (outArr) env->SetFloatArrayRegion(outArr, 0, 6, resultVec);
        return outArr;
    }

    ScopedUtfChars kemarStr(env, kemarPathJ);
    ScopedUtfChars hrtfPathStr(env, hrtfPackPathJ);
    ScopedUtfChars outPathStr(env, outputPathJ);
    ScopedUtfChars presetIdStr(env, presetIdJ);
    ScopedUtfChars presetNameStr(env, presetNameJ);
    ScopedUtfChars hrtfNameStr(env, hrtfPackNameJ);
    ScopedUtfChars versionStr(env, appVersionJ);
    ScopedUtfChars authorStr(env, authorJ);

    arbiter::OfflineExportConfig cfg = unpackExportConfig(
        env, kemarStr, hrtfPathStr, presetIdStr, presetNameStr, hrtfNameStr,
        versionStr, authorStr, floatParamsJ, intParamsJ, manualPathFlatJ
    );

    arbiter::DecodedAudioBuffer decoded;
    std::string decodeErr;
    if (!decodeAudioFromFdNative(static_cast<int>(fd), static_cast<int64_t>(offset), static_cast<int64_t>(length),
                                 cfg.trimStartMs, cfg.trimEndMs, decoded, decodeErr)) {
        const bool wasCancelled = gExportCancel.load(std::memory_order_acquire);
        setExportLastError(decodeErr);
        resultVec[0] = wasCancelled ? -1.0f : 0.0f;
        env->SetFloatArrayRegion(outArr, 0, 6, resultVec);
        gExportPhase.store(0, std::memory_order_relaxed);
        return outArr;
    }

    gExportPhase.store(2, std::memory_order_relaxed);
    auto res = arbiter::OfflineExportEngine::renderToFile(
        decoded,
        cfg,
        kemarStr.chars ? kemarStr.chars : "",
        outPathStr.chars ? outPathStr.chars : "",
        [](float p) {
            if (p >= 0.99f) {
                gExportPhase.store(3, std::memory_order_relaxed);
                gExportProgress.store(0.92f, std::memory_order_relaxed);
            } else {
                gExportProgress.store(0.22f + 0.68f * std::clamp(p, 0.0f, 1.0f), std::memory_order_relaxed);
            }
        },
        &gExportCancel
    );
    gExportPhase.store(0, std::memory_order_relaxed);
    if (!res.success && !res.errorMessage.empty()) {
        setExportLastError(res.errorMessage);
    }

    resultVec[0] = res.success ? 1.0f : (res.cancelled ? -1.0f : 0.0f);
    resultVec[1] = static_cast<float>(res.outputFrames);
    resultVec[2] = static_cast<float>(res.outputSampleRate);
    resultVec[3] = res.measuredIntegratedLufs;
    resultVec[4] = res.measuredTruePeakDbtp;
    resultVec[5] = static_cast<float>(res.renderElapsedMs);
    env->SetFloatArrayRegion(outArr, 0, 6, resultVec);
    return outArr;
    JNI_CATCH_RET("nativeRenderFromFd", nullptr)
}

JNIEXPORT jfloatArray JNICALL
Java_com_sniperoftdm_arbitalstar_export_NativeOfflineExporter_nativeRenderToFile(
        JNIEnv* env, jobject,
        jfloatArray pcmInput, jint srcSampleRate, jint srcChannels,
        jstring kemarPathJ, jstring hrtfPackPathJ, jstring outputPathJ,
        jstring presetIdJ, jstring presetNameJ, jstring hrtfPackNameJ,
        jstring appVersionJ, jstring authorJ,
        jfloatArray floatParamsJ, jintArray intParamsJ, jfloatArray manualPathFlatJ) {
    JNI_TRY
    gExportProgress.store(0.22f, std::memory_order_relaxed);
    gExportPhase.store(2, std::memory_order_relaxed);
    gExportCancel.store(false, std::memory_order_release);
    setExportLastError("");

    jfloatArray outArr = env->NewFloatArray(6);
    float resultVec[6] = {0.0f, 0.0f, 48000.0f, -70.0f, -120.0f, 0.0f};
    if (!outArr || !pcmInput || !kemarPathJ || !outputPathJ || !floatParamsJ || !intParamsJ) {
        setExportLastError("Invalid export parameters.");
        if (outArr) env->SetFloatArrayRegion(outArr, 0, 6, resultVec);
        return outArr;
    }

    ScopedUtfChars kemarStr(env, kemarPathJ);
    ScopedUtfChars hrtfPathStr(env, hrtfPackPathJ);
    ScopedUtfChars outPathStr(env, outputPathJ);
    ScopedUtfChars presetIdStr(env, presetIdJ);
    ScopedUtfChars presetNameStr(env, presetNameJ);
    ScopedUtfChars hrtfNameStr(env, hrtfPackNameJ);
    ScopedUtfChars versionStr(env, appVersionJ);
    ScopedUtfChars authorStr(env, authorJ);

    const jsize pcmLen = env->GetArrayLength(pcmInput);
    arbiter::DecodedAudioBuffer decoded;
    decoded.sampleRate = static_cast<int>(srcSampleRate);
    decoded.channels = static_cast<int>(srcChannels);
    decoded.samples.resize(static_cast<size_t>(std::max<jsize>(0, pcmLen)));
    if (pcmLen > 0) {
        env->GetFloatArrayRegion(pcmInput, 0, pcmLen, decoded.samples.data());
        if (clearPendingJniException(env)) {
            setExportLastError("Failed reading PCM buffer.");
            env->SetFloatArrayRegion(outArr, 0, 6, resultVec);
            return outArr;
        }
    }

    arbiter::OfflineExportConfig cfg = unpackExportConfig(
        env, kemarStr, hrtfPathStr, presetIdStr, presetNameStr, hrtfNameStr,
        versionStr, authorStr, floatParamsJ, intParamsJ, manualPathFlatJ
    );

    auto res = arbiter::OfflineExportEngine::renderToFile(
        decoded,
        cfg,
        kemarStr.chars ? kemarStr.chars : "",
        outPathStr.chars ? outPathStr.chars : "",
        [](float p) {
            if (p >= 0.99f) {
                gExportPhase.store(3, std::memory_order_relaxed);
                gExportProgress.store(0.92f, std::memory_order_relaxed);
            } else {
                gExportProgress.store(0.22f + 0.68f * std::clamp(p, 0.0f, 1.0f), std::memory_order_relaxed);
            }
        },
        &gExportCancel
    );
    gExportPhase.store(0, std::memory_order_relaxed);
    if (!res.success && !res.errorMessage.empty()) {
        setExportLastError(res.errorMessage);
    }

    resultVec[0] = res.success ? 1.0f : (res.cancelled ? -1.0f : 0.0f);
    resultVec[1] = static_cast<float>(res.outputFrames);
    resultVec[2] = static_cast<float>(res.outputSampleRate);
    resultVec[3] = res.measuredIntegratedLufs;
    resultVec[4] = res.measuredTruePeakDbtp;
    resultVec[5] = static_cast<float>(res.renderElapsedMs);
    env->SetFloatArrayRegion(outArr, 0, 6, resultVec);
    return outArr;
    JNI_CATCH_RET("nativeRenderToFile", nullptr)
}

} // extern "C"
