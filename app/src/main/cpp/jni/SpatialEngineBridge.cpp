// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#include "OboeAudioPlayer.h"
#include "export/OfflineExportEngine.h"
#include <android/asset_manager_jni.h>
#include <android/log.h>
#include <atomic>
#include <exception>
#include <jni.h>
#include <memory>
#include <mutex>

#define JNI_LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "SpatialEngineBridge", __VA_ARGS__)

namespace {
std::mutex gPlayerMutex;
std::shared_ptr<arbiter::OboeAudioPlayer> gAudioPlayer;
std::atomic<float> gExportProgress{0.0f};
std::atomic<bool> gExportCancel{false};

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

// --- Q8 Stage 1: Offline 8D Spatial Export JNI Bridge (same C++20 DSP library as live) ---

JNIEXPORT jfloat JNICALL
Java_com_sniperoftdm_arbitalstar_export_NativeOfflineExporter_nativeGetProgress(JNIEnv*, jobject) {
    return gExportProgress.load(std::memory_order_relaxed);
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_export_NativeOfflineExporter_nativeCancel(JNIEnv*, jobject) {
    gExportCancel.store(true, std::memory_order_release);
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
    gExportProgress.store(0.0f, std::memory_order_relaxed);
    gExportCancel.store(false, std::memory_order_release);

    jfloatArray outArr = env->NewFloatArray(6);
    float resultVec[6] = {0.0f, 0.0f, 48000.0f, -70.0f, -120.0f, 0.0f};
    if (!outArr || !pcmInput || !kemarPathJ || !outputPathJ || !floatParamsJ || !intParamsJ) {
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
            env->SetFloatArrayRegion(outArr, 0, 6, resultVec);
            return outArr;
        }
    }

    const jsize fLen = env->GetArrayLength(floatParamsJ);
    std::vector<float> fp(static_cast<size_t>(std::max<jsize>(32, fLen)), 0.0f);
    if (fLen > 0) env->GetFloatArrayRegion(floatParamsJ, 0, fLen, fp.data());

    const jsize iLen = env->GetArrayLength(intParamsJ);
    std::vector<int32_t> ip(static_cast<size_t>(std::max<jsize>(32, iLen)), 0);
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
        versionStr.chars ? versionStr.chars : "1.7.0-export",
        authorStr.chars ? authorStr.chars : "SniperOfTDM"
    );

    // Unpack float parameters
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

    // Unpack int/bool parameters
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

    auto res = arbiter::OfflineExportEngine::renderToFile(
        decoded,
        cfg,
        kemarStr.chars ? kemarStr.chars : "",
        outPathStr.chars ? outPathStr.chars : "",
        [](float p) { gExportProgress.store(p, std::memory_order_relaxed); },
        &gExportCancel
    );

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
