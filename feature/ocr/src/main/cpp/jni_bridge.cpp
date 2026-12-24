#include "ppocr_engine.h"

#include <android/asset_manager_jni.h>
#include <android/bitmap.h>
#include <jni.h>

#include <string>

namespace {

std::string jstringToUtf8(JNIEnv* env, jstring value) {
    if (value == nullptr) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_org_glimpse_feature_ocr_NativePpOcrBridge_nativeIsNcnnCompiled(
    JNIEnv* /*env*/,
    jobject /*thiz*/
) {
    return glimpse::ocr::PpOcrEngine::isNcnnCompiled() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL
Java_org_glimpse_feature_ocr_NativePpOcrBridge_nativeInit(
    JNIEnv* env,
    jobject /*thiz*/,
    jstring detParam,
    jstring detBin,
    jstring recParam,
    jstring recBin,
    jstring keysPath,
    jboolean useVulkan,
    jint numThreads
) {
    auto* engine = new glimpse::ocr::PpOcrEngine();
    const bool ok = engine->init(
        jstringToUtf8(env, detParam),
        jstringToUtf8(env, detBin),
        jstringToUtf8(env, recParam),
        jstringToUtf8(env, recBin),
        jstringToUtf8(env, keysPath),
        useVulkan == JNI_TRUE,
        static_cast<int>(numThreads)
    );
    if (!ok) {
        delete engine;
        return 0L;
    }
    return reinterpret_cast<jlong>(engine);
}

JNIEXPORT jlong JNICALL
Java_org_glimpse_feature_ocr_NativePpOcrBridge_nativeInitFromAssets(
    JNIEnv* env,
    jobject /*thiz*/,
    jobject assetManager,
    jstring assetDir,
    jboolean useVulkan,
    jint numThreads
) {
    AAssetManager* mgr = AAssetManager_fromJava(env, assetManager);
    if (mgr == nullptr) {
        return 0L;
    }
    auto* engine = new glimpse::ocr::PpOcrEngine();
    const bool ok = engine->initFromAssets(
        mgr,
        jstringToUtf8(env, assetDir),
        useVulkan == JNI_TRUE,
        static_cast<int>(numThreads)
    );
    if (!ok) {
        delete engine;
        return 0L;
    }
    return reinterpret_cast<jlong>(engine);
}

JNIEXPORT jobjectArray JNICALL
Java_org_glimpse_feature_ocr_NativePpOcrBridge_nativeRecognize(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jobject bitmap,
    jint maxSideLen
) {
    jclass boxClass = env->FindClass("org/glimpse/feature/ocr/NativeTextBox");
    if (boxClass == nullptr) {
        return nullptr;
    }

    if (handle == 0L || bitmap == nullptr) {
        return env->NewObjectArray(0, boxClass, nullptr);
    }

    AndroidBitmapInfo info{};
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS) {
        return env->NewObjectArray(0, boxClass, nullptr);
    }
    if (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888) {
        return env->NewObjectArray(0, boxClass, nullptr);
    }

    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) {
        return env->NewObjectArray(0, boxClass, nullptr);
    }

    auto* engine = reinterpret_cast<glimpse::ocr::PpOcrEngine*>(handle);
    const auto results = engine->recognizeRgba(
        static_cast<const uint8_t*>(pixels),
        static_cast<int>(info.width),
        static_cast<int>(info.height),
        static_cast<int>(info.stride),
        static_cast<int>(maxSideLen)
    );

    AndroidBitmap_unlockPixels(env, bitmap);

    jmethodID ctor = env->GetMethodID(boxClass, "<init>", "(Ljava/lang/String;FFFFF)V");
    if (ctor == nullptr) {
        return env->NewObjectArray(0, boxClass, nullptr);
    }

    jobjectArray out = env->NewObjectArray(static_cast<jsize>(results.size()), boxClass, nullptr);
    for (jsize i = 0; i < static_cast<jsize>(results.size()); ++i) {
        const auto& r = results[i];
        jstring text = env->NewStringUTF(r.text.c_str());
        jobject box = env->NewObject(boxClass, ctor, text, r.left, r.top, r.right, r.bottom, r.confidence);
        env->SetObjectArrayElement(out, i, box);
        env->DeleteLocalRef(box);
        env->DeleteLocalRef(text);
    }
    return out;
}

JNIEXPORT void JNICALL
Java_org_glimpse_feature_ocr_NativePpOcrBridge_nativeRelease(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle
) {
    if (handle != 0L) {
        delete reinterpret_cast<glimpse::ocr::PpOcrEngine*>(handle);
    }
}

} // extern "C"
