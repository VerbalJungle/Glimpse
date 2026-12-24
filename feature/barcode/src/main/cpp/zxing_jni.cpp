#include <android/bitmap.h>
#include <jni.h>

#include <algorithm>
#include <string>

#if GLIMPSE_HAS_ZXING
#include "Barcode.h"
#include "BarcodeFormat.h"
#include "ImageView.h"
#include "ReadBarcode.h"
#include "ReaderOptions.h"
#endif

extern "C" {

JNIEXPORT jobjectArray JNICALL
Java_org_glimpse_feature_barcode_NativeBarcodeBridge_nativeScanBitmap(
    JNIEnv* env,
    jobject /*thiz*/,
    jobject bitmap
) {
    jclass dtoClass = env->FindClass("org/glimpse/feature/barcode/NativeBarcode");
    if (dtoClass == nullptr) {
        return nullptr;
    }

#if GLIMPSE_HAS_ZXING
    if (bitmap == nullptr) {
        return env->NewObjectArray(0, dtoClass, nullptr);
    }

    AndroidBitmapInfo info{};
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS) {
        return env->NewObjectArray(0, dtoClass, nullptr);
    }
    if (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 || info.width == 0 || info.height == 0) {
        return env->NewObjectArray(0, dtoClass, nullptr);
    }

    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) {
        return env->NewObjectArray(0, dtoClass, nullptr);
    }

    ZXing::ImageView image(
        static_cast<const uint8_t*>(pixels),
        static_cast<int>(info.width),
        static_cast<int>(info.height),
        ZXing::ImageFormat::RGBA,
        static_cast<int>(info.stride)
    );

    ZXing::ReaderOptions options;
    options.setTryHarder(true);
    options.setTryRotate(true);
    options.setTryInvert(true);
    options.setTryDownscale(true);

    const auto barcodes = ZXing::ReadBarcodes(image, options);
    AndroidBitmap_unlockPixels(env, bitmap);

    jmethodID ctor = env->GetMethodID(
        dtoClass,
        "<init>",
        "(Ljava/lang/String;Ljava/lang/String;FFFF)V"
    );
    if (ctor == nullptr) {
        return env->NewObjectArray(0, dtoClass, nullptr);
    }

    const float w = static_cast<float>(info.width);
    const float h = static_cast<float>(info.height);

    jobjectArray out = env->NewObjectArray(static_cast<jsize>(barcodes.size()), dtoClass, nullptr);
    for (jsize i = 0; i < static_cast<jsize>(barcodes.size()); ++i) {
        const auto& bc = barcodes[i];
        const std::string text = bc.text();
        const std::string format = ZXing::ToString(bc.format());
        const auto pos = bc.position();

        const int minX = std::min({pos.topLeft().x, pos.topRight().x, pos.bottomRight().x, pos.bottomLeft().x});
        const int maxX = std::max({pos.topLeft().x, pos.topRight().x, pos.bottomRight().x, pos.bottomLeft().x});
        const int minY = std::min({pos.topLeft().y, pos.topRight().y, pos.bottomRight().y, pos.bottomLeft().y});
        const int maxY = std::max({pos.topLeft().y, pos.topRight().y, pos.bottomRight().y, pos.bottomLeft().y});

        jstring jText = env->NewStringUTF(text.c_str());
        jstring jFormat = env->NewStringUTF(format.c_str());
        jobject item = env->NewObject(
            dtoClass,
            ctor,
            jText,
            jFormat,
            std::clamp(static_cast<float>(minX) / w, 0.0f, 1.0f),
            std::clamp(static_cast<float>(minY) / h, 0.0f, 1.0f),
            std::clamp(static_cast<float>(maxX) / w, 0.0f, 1.0f),
            std::clamp(static_cast<float>(maxY) / h, 0.0f, 1.0f)
        );
        env->SetObjectArrayElement(out, i, item);
        env->DeleteLocalRef(item);
        env->DeleteLocalRef(jFormat);
        env->DeleteLocalRef(jText);
    }
    return out;
#else
    (void)bitmap;
    return env->NewObjectArray(0, dtoClass, nullptr);
#endif
}

} // extern "C"
