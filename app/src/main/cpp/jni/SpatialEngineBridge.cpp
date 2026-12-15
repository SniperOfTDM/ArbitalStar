#include "OboeAudioPlayer.h"
#include <android/asset_manager_jni.h>
#include <jni.h>
#include <memory>

static std::unique_ptr<arbiter::OboeAudioPlayer> gAudioPlayer;

extern "C" {

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_create(JNIEnv*, jobject) {
    if (!gAudioPlayer) {
        gAudioPlayer = std::make_unique<arbiter::OboeAudioPlayer>();
    }
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_destroy(JNIEnv*, jobject) {
    gAudioPlayer.reset();
}

JNIEXPORT jboolean JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_initHrtfAssets(JNIEnv* env, jobject, jobject assetManager) {
    if (gAudioPlayer && assetManager) {
        AAssetManager* nativeMgr = AAssetManager_fromJava(env, assetManager);
        if (nativeMgr) {
            return gAudioPlayer->initSpatialAssets(nativeMgr) ? JNI_TRUE : JNI_FALSE;
        }
    }
    return JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_loadAndStart(
        JNIEnv*, jobject, jint fd, jlong offset, jlong length, jlong startPositionMs, jboolean autoPlay) {
    if (!gAudioPlayer) return JNI_FALSE;
    return gAudioPlayer->load(fd, offset, length, startPositionMs, autoPlay == JNI_TRUE) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_preloadNext(
        JNIEnv*, jobject, jint fd, jlong offset, jlong length) {
    if (!gAudioPlayer) return JNI_FALSE;
    return gAudioPlayer->preloadNext(fd, offset, length) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_clearPreloadedNext(JNIEnv*, jobject) {
    if (gAudioPlayer) gAudioPlayer->clearPreloadedNext();
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setGaplessEnabled(JNIEnv*, jobject, jboolean enabled) {
    if (gAudioPlayer) gAudioPlayer->setGaplessEnabled(enabled == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_consumeGaplessTransition(JNIEnv*, jobject) {
    return (gAudioPlayer && gAudioPlayer->consumeGaplessTransition()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_start(JNIEnv*, jobject) {
    if (gAudioPlayer) gAudioPlayer->start();
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_pause(JNIEnv*, jobject) {
    if (gAudioPlayer) gAudioPlayer->pause();
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_stop(JNIEnv*, jobject) {
    if (gAudioPlayer) gAudioPlayer->stop();
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_seekTo(JNIEnv*, jobject, jlong positionMs) {
    if (gAudioPlayer) gAudioPlayer->seekTo(positionMs);
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setVolume(JNIEnv*, jobject, jfloat volume) {
    if (gAudioPlayer) gAudioPlayer->setVolume(volume);
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setBalance(JNIEnv*, jobject, jfloat balance) {
    if (gAudioPlayer) gAudioPlayer->setBalance(balance);
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setPlaybackSpeed(JNIEnv*, jobject, jfloat speed) {
    if (gAudioPlayer) gAudioPlayer->setPlaybackSpeed(speed);
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setNormalizationEnabled(JNIEnv*, jobject, jboolean enabled) {
    if (gAudioPlayer) gAudioPlayer->setNormalizationEnabled(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setAudioGlazeEnabled(JNIEnv*, jobject, jboolean enabled) {
    if (gAudioPlayer) gAudioPlayer->setAudioGlazeEnabled(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setEqEnabled(JNIEnv*, jobject, jboolean enabled) {
    if (gAudioPlayer) gAudioPlayer->setEqEnabled(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setEqBandLevel(JNIEnv*, jobject, jint bandIndex, jfloat levelDb) {
    if (gAudioPlayer) gAudioPlayer->setEqBandLevel(bandIndex, levelDb);
}

JNIEXPORT jlong JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_getPositionMs(JNIEnv*, jobject) {
    return gAudioPlayer ? static_cast<jlong>(gAudioPlayer->getCurrentPositionMs()) : 0L;
}

JNIEXPORT jlong JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_getDurationMs(JNIEnv*, jobject) {
    return gAudioPlayer ? static_cast<jlong>(gAudioPlayer->getDurationMs()) : 0L;
}

JNIEXPORT jboolean JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_isPlaying(JNIEnv*, jobject) {
    return (gAudioPlayer && gAudioPlayer->isPlaying()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_isTrackFinished(JNIEnv*, jobject) {
    return (gAudioPlayer && gAudioPlayer->isTrackFinished()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setSpatialPosition(JNIEnv*, jobject, jfloat x, jfloat y, jfloat z) {
    if (gAudioPlayer && gAudioPlayer->getSpatializerNode()) {
        gAudioPlayer->getSpatializerNode()->setPosition(x, y, z);
    }
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setSpatialSphericalPosition(
        JNIEnv*, jobject, jfloat azimuthDeg, jfloat elevationDeg, jfloat distance) {
    if (gAudioPlayer && gAudioPlayer->getSpatializerNode()) {
        gAudioPlayer->getSpatializerNode()->setSphericalPosition(azimuthDeg, elevationDeg, distance);
    }
}

JNIEXPORT jfloatArray JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_getSpatialPosition(JNIEnv* env, jobject) {
    jfloatArray result = env->NewFloatArray(3);
    if (result) {
        float pos[3] = {0.0f, 0.0f, -1.0f};
        if (gAudioPlayer && gAudioPlayer->getSpatializerNode()) {
            gAudioPlayer->getSpatializerNode()->getPosition(pos[0], pos[1], pos[2]);
        }
        env->SetFloatArrayRegion(result, 0, 3, pos);
    }
    return result;
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setSpatialEnabled(JNIEnv*, jobject, jboolean enabled) {
    if (gAudioPlayer && gAudioPlayer->getSpatializerNode()) {
        gAudioPlayer->getSpatializerNode()->setSpatializerEnabled(enabled == JNI_TRUE);
    }
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setEnhancedElevationEnabled(JNIEnv*, jobject, jboolean enhanced) {
    if (gAudioPlayer && gAudioPlayer->getSpatializerNode()) {
        gAudioPlayer->getSpatializerNode()->setEnhancedElevationEnabled(enhanced == JNI_TRUE);
    }
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setHrtfPinnaScale(JNIEnv*, jobject, jfloat scale) {
    if (gAudioPlayer && gAudioPlayer->getSpatializerNode()) {
        gAudioPlayer->getSpatializerNode()->setPinnaScale(scale);
    }
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setHrtfDataset(JNIEnv*, jobject, jint datasetIndex) {
    if (gAudioPlayer && gAudioPlayer->getSpatializerNode()) {
        gAudioPlayer->getSpatializerNode()->setHrtfDataset(datasetIndex);
    }
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setWideStereoEnabled(JNIEnv*, jobject, jboolean enabled) {
    if (gAudioPlayer && gAudioPlayer->getSpatializerNode()) {
        gAudioPlayer->getSpatializerNode()->setWideStereoEnabled(enabled == JNI_TRUE);
    }
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setRoomMode(JNIEnv*, jobject, jint roomMode) {
    if (gAudioPlayer && gAudioPlayer->getSpatializerNode()) {
        gAudioPlayer->getSpatializerNode()->setRoomMode(roomMode);
    }
}

JNIEXPORT jboolean JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_loadExternalHrtfFile(JNIEnv* env, jobject, jstring path) {
    if (!gAudioPlayer || !gAudioPlayer->getSpatializerNode() || !path) {
        return JNI_FALSE;
    }
    const char* utf = env->GetStringUTFChars(path, nullptr);
    if (!utf) return JNI_FALSE;
    bool ok = gAudioPlayer->getSpatializerNode()->loadExternalHrtfFile(utf);
    env->ReleaseStringUTFChars(path, utf);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_useBuiltInHrtf(JNIEnv*, jobject) {
    if (gAudioPlayer && gAudioPlayer->getSpatializerNode()) {
        gAudioPlayer->getSpatializerNode()->useBuiltInHrtf();
    }
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setStereoSpreadDeg(JNIEnv*, jobject, jfloat spreadDeg) {
    if (gAudioPlayer && gAudioPlayer->getSpatializerNode()) {
        gAudioPlayer->getSpatializerNode()->setStereoSpreadDeg(spreadDeg);
    }
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setRoomSize(JNIEnv*, jobject, jfloat sizeScale) {
    if (gAudioPlayer && gAudioPlayer->getSpatializerNode()) {
        gAudioPlayer->getSpatializerNode()->setRoomSize(sizeScale);
    }
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setRoomDamping(JNIEnv*, jobject, jfloat dampingAlpha) {
    if (gAudioPlayer && gAudioPlayer->getSpatializerNode()) {
        gAudioPlayer->getSpatializerNode()->setRoomDamping(dampingAlpha);
    }
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_setBassAnchorEnabled(JNIEnv*, jobject, jboolean enabled) {
    if (gAudioPlayer && gAudioPlayer->getSpatializerNode()) {
        gAudioPlayer->getSpatializerNode()->setBassAnchorEnabled(enabled == JNI_TRUE);
    }
}

JNIEXPORT void JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_notifyOutputDeviceType(JNIEnv*, jobject, jint type) {
    if (gAudioPlayer && gAudioPlayer->getSpatializerNode()) {
        gAudioPlayer->getSpatializerNode()->notifyOutputDeviceType(type);
    }
}

JNIEXPORT jfloatArray JNICALL
Java_com_sniperoftdm_arbitalstar_engine_NativeSpatialEngine_getVisualizationMetrics(JNIEnv* env, jobject) {
    jfloatArray result = env->NewFloatArray(5);
    if (result) {
        float metrics[5] = {0.0f, 0.0f, -1.0f, 0.0f, 0.0f};
        if (gAudioPlayer) {
            if (auto* node = gAudioPlayer->getSpatializerNode()) {
                node->getPosition(metrics[0], metrics[1], metrics[2]);
            }
            gAudioPlayer->getOutputRms(metrics[3], metrics[4]);
        }
        env->SetFloatArrayRegion(result, 0, 5, metrics);
    }
    return result;
}

} // extern "C"
