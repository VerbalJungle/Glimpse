#pragma once

#include <android/asset_manager.h>

#include <cstdint>
#include <string>
#include <vector>

#if GLIMPSE_HAS_NCNN
#include <net.h>
#endif

namespace glimpse::ocr {

struct TextBoxResult {
    std::string text;
    float left = 0.0f;
    float top = 0.0f;
    float right = 0.0f;
    float bottom = 0.0f;
    float confidence = 0.0f;
};

class PpOcrEngine {
public:
    PpOcrEngine() = default;
    ~PpOcrEngine() = default;

    PpOcrEngine(const PpOcrEngine&) = delete;
    PpOcrEngine& operator=(const PpOcrEngine&) = delete;

    static bool isNcnnCompiled() noexcept;

    bool init(
        const std::string& detParamPath,
        const std::string& detBinPath,
        const std::string& recParamPath,
        const std::string& recBinPath,
        const std::string& keysPath,
        bool useVulkan,
        int numThreads
    );

    bool initFromAssets(
        AAssetManager* assetManager,
        const std::string& assetDir,
        bool useVulkan,
        int numThreads
    );

    std::vector<TextBoxResult> recognizeRgba(
        const uint8_t* rgbaPixels,
        int width,
        int height,
        int strideBytes,
        int maxSideLen
    ) const;

private:
    void configureOptions(bool useVulkan);
    bool loadKeys(const std::string& keysPath);
    bool loadKeysFromString(const std::string& content);

    struct CandidateBox {
        int x0 = 0;
        int y0 = 0;
        int x1 = 0;
        int y1 = 0;
        float score = 0.0f;
    };

    static std::vector<CandidateBox> decodeDbNetProbMap(
        const float* probMap,
        int mapW,
        int mapH,
        int origW,
        int origH,
        float binaryThreshold = 0.3f,
        float boxThreshold = 0.5f,
        float unclipRatio = 1.6f
    );

    std::pair<std::string, float> ctcGreedyDecode(
        const float* logits,
        int timeSteps,
        int numClasses,
        int rowStrideFloats
    ) const;

    bool initialized_ = false;
    int numThreads_ = 4;
    std::vector<std::string> keys_;

#if GLIMPSE_HAS_NCNN
    ncnn::Net detNet_;
    ncnn::Net recNet_;
#endif
};

} // namespace glimpse::ocr
