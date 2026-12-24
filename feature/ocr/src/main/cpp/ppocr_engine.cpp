#include "ppocr_engine.h"

#include <android/log.h>

#include <algorithm>
#include <cmath>
#include <fstream>
#include <queue>
#include <sstream>

#if GLIMPSE_HAS_NCNN
#include <mat.h>
#include <platform.h>
#if NCNN_VULKAN
#include <gpu.h>
#endif
#endif

#define LOG_TAG "GlimpseOCR"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace glimpse::ocr {

namespace {
constexpr int kRecTargetHeight = 48;
constexpr int kRecMinWidth = 16;
constexpr int kRecMaxWidth = 640;
constexpr int kCropPaddingPx = 2;
constexpr int kMinBoxSizePx = 4;

constexpr const char* kDetParamName = "det.ncnn.param";
constexpr const char* kDetBinName = "det.ncnn.bin";
constexpr const char* kRecParamName = "rec.ncnn.param";
constexpr const char* kRecBinName = "rec.ncnn.bin";
constexpr const char* kKeysName = "keys.txt";

bool readAssetToString(AAssetManager* mgr, const std::string& path, std::string& out) {
    AAsset* asset = AAssetManager_open(mgr, path.c_str(), AASSET_MODE_BUFFER);
    if (asset == nullptr) {
        LOGE("Failed to open asset: %s", path.c_str());
        return false;
    }
    const off_t length = AAsset_getLength(asset);
    if (length <= 0) {
        AAsset_close(asset);
        LOGE("Asset is empty: %s", path.c_str());
        return false;
    }
    out.resize(static_cast<size_t>(length));
    const int bytesRead = AAsset_read(asset, out.data(), static_cast<size_t>(length));
    AAsset_close(asset);
    if (bytesRead != length) {
        LOGE("Short read for asset %s (%d / %ld)", path.c_str(), bytesRead, static_cast<long>(length));
        return false;
    }
    return true;
}
} // namespace

bool PpOcrEngine::isNcnnCompiled() noexcept {
#if GLIMPSE_HAS_NCNN
    return true;
#else
    return false;
#endif
}

bool PpOcrEngine::loadKeysFromString(const std::string& content) {
    std::istringstream in(content);
    keys_.clear();
    // CTC index 0 is reserved for blank token.
    keys_.emplace_back("");

    std::string line;
    while (std::getline(in, line)) {
        if (!line.empty() && line.back() == '\r') {
            line.pop_back();
        }
        keys_.push_back(std::move(line));
    }

    // PP-OCR dictionaries append space token at the end.
    keys_.emplace_back(" ");
    return keys_.size() > 2;
}

bool PpOcrEngine::loadKeys(const std::string& keysPath) {
    std::ifstream in(keysPath);
    if (!in.is_open()) {
        LOGE("Failed to open dictionary file: %s", keysPath.c_str());
        return false;
    }

    std::ostringstream ss;
    ss << in.rdbuf();
    return loadKeysFromString(ss.str());
}

void PpOcrEngine::configureOptions(bool useVulkan) {
#if GLIMPSE_HAS_NCNN
#if NCNN_VULKAN
    const bool enableVulkan = useVulkan && ncnn::get_gpu_count() > 0;
    if (useVulkan && !enableVulkan) {
        LOGW("Vulkan requested, but no Vulkan GPU devices found; falling back to CPU.");
    }
#else
    const bool enableVulkan = false;
    if (useVulkan) {
        LOGI("Vulkan requested, but ncnn was built without Vulkan support; using CPU.");
    }
#endif

    detNet_.opt.num_threads = numThreads_;
    recNet_.opt.num_threads = numThreads_;
    detNet_.opt.use_vulkan_compute = enableVulkan;
    recNet_.opt.use_vulkan_compute = enableVulkan;
    detNet_.opt.use_fp16_storage = true;
    recNet_.opt.use_fp16_storage = true;
    detNet_.opt.use_fp16_arithmetic = true;
    recNet_.opt.use_fp16_arithmetic = true;
#else
    (void)useVulkan;
#endif
}

bool PpOcrEngine::init(
    const std::string& detParamPath,
    const std::string& detBinPath,
    const std::string& recParamPath,
    const std::string& recBinPath,
    const std::string& keysPath,
    bool useVulkan,
    int numThreads
) {
    numThreads_ = std::clamp(numThreads, 1, 8);
    initialized_ = false;

#if GLIMPSE_HAS_NCNN
    if (!loadKeys(keysPath)) {
        return false;
    }

    detNet_.clear();
    recNet_.clear();
    configureOptions(useVulkan);

    if (detNet_.load_param(detParamPath.c_str()) != 0 ||
        detNet_.load_model(detBinPath.c_str()) != 0) {
        LOGE("Failed to load detection model: %s / %s", detParamPath.c_str(), detBinPath.c_str());
        return false;
    }

    if (recNet_.load_param(recParamPath.c_str()) != 0 ||
        recNet_.load_model(recBinPath.c_str()) != 0) {
        LOGE("Failed to load recognition model: %s / %s", recParamPath.c_str(), recBinPath.c_str());
        return false;
    }

    initialized_ = true;
    LOGI("PP-OCR engine initialized from files (threads=%d, vulkan=%d, keys=%zu)",
         numThreads_, detNet_.opt.use_vulkan_compute ? 1 : 0, keys_.size());
    return true;
#else
    (void)detParamPath;
    (void)detBinPath;
    (void)recParamPath;
    (void)recBinPath;
    (void)keysPath;
    (void)useVulkan;
    LOGW("init() called, but glimpse_ocr was compiled without ncnn (GLIMPSE_HAS_NCNN=0).");
    return false;
#endif
}

bool PpOcrEngine::initFromAssets(
    AAssetManager* assetManager,
    const std::string& assetDir,
    bool useVulkan,
    int numThreads
) {
    numThreads_ = std::clamp(numThreads, 1, 8);
    initialized_ = false;

#if GLIMPSE_HAS_NCNN
    if (assetManager == nullptr) {
        LOGE("initFromAssets() called with null AAssetManager.");
        return false;
    }

    const std::string prefix = assetDir.empty() ? "" : (assetDir.back() == '/' ? assetDir : assetDir + "/");

    std::string keysContent;
    if (!readAssetToString(assetManager, prefix + kKeysName, keysContent)) {
        return false;
    }
    if (!loadKeysFromString(keysContent)) {
        LOGE("Failed to parse keys dictionary from assets.");
        return false;
    }

    detNet_.clear();
    recNet_.clear();
    configureOptions(useVulkan);

    const std::string detParam = prefix + kDetParamName;
    const std::string detBin = prefix + kDetBinName;
    const std::string recParam = prefix + kRecParamName;
    const std::string recBin = prefix + kRecBinName;

    if (detNet_.load_param(assetManager, detParam.c_str()) != 0 ||
        detNet_.load_model(assetManager, detBin.c_str()) != 0) {
        LOGE("Failed to load detection model from assets: %s / %s", detParam.c_str(), detBin.c_str());
        return false;
    }

    if (recNet_.load_param(assetManager, recParam.c_str()) != 0 ||
        recNet_.load_model(assetManager, recBin.c_str()) != 0) {
        LOGE("Failed to load recognition model from assets: %s / %s", recParam.c_str(), recBin.c_str());
        return false;
    }

    initialized_ = true;
    LOGI("PP-OCR engine initialized from assets '%s' (threads=%d, vulkan=%d, keys=%zu)",
         prefix.c_str(), numThreads_, detNet_.opt.use_vulkan_compute ? 1 : 0, keys_.size());
    return true;
#else
    (void)assetManager;
    (void)assetDir;
    (void)useVulkan;
    LOGW("initFromAssets() called, but glimpse_ocr was compiled without ncnn (GLIMPSE_HAS_NCNN=0).");
    return false;
#endif
}

std::vector<PpOcrEngine::CandidateBox> PpOcrEngine::decodeDbNetProbMap(
    const float* probMap,
    int mapW,
    int mapH,
    int origW,
    int origH,
    float binaryThreshold,
    float boxThreshold,
    float unclipRatio
) {
    const int total = mapW * mapH;
    std::vector<uint8_t> visited(static_cast<size_t>(total), 0);
    std::vector<CandidateBox> boxes;
    std::queue<int> queue;

    const float scaleX = static_cast<float>(origW) / static_cast<float>(mapW);
    const float scaleY = static_cast<float>(origH) / static_cast<float>(mapH);

    static constexpr int dx[4] = {1, -1, 0, 0};
    static constexpr int dy[4] = {0, 0, 1, -1};

    for (int y = 0; y < mapH; ++y) {
        for (int x = 0; x < mapW; ++x) {
            const int startIdx = y * mapW + x;
            if (visited[startIdx] || probMap[startIdx] < binaryThreshold) {
                continue;
            }

            visited[startIdx] = 1;
            queue.push(startIdx);

            int minX = x, maxX = x;
            int minY = y, maxY = y;
            double scoreSum = 0.0;
            int pixelCount = 0;

            while (!queue.empty()) {
                const int idx = queue.front();
                queue.pop();

                const int cy = idx / mapW;
                const int cx = idx - cy * mapW;

                minX = std::min(minX, cx);
                maxX = std::max(maxX, cx);
                minY = std::min(minY, cy);
                maxY = std::max(maxY, cy);
                scoreSum += probMap[idx];
                ++pixelCount;

                for (int d = 0; d < 4; ++d) {
                    const int nx = cx + dx[d];
                    const int ny = cy + dy[d];
                    if (nx < 0 || ny < 0 || nx >= mapW || ny >= mapH) continue;
                    const int nIdx = ny * mapW + nx;
                    if (!visited[nIdx] && probMap[nIdx] >= binaryThreshold) {
                        visited[nIdx] = 1;
                        queue.push(nIdx);
                    }
                }
            }

            if (pixelCount < 4) continue;
            const float meanScore = static_cast<float>(scoreSum / static_cast<double>(pixelCount));
            if (meanScore < boxThreshold) continue;

            // Unclip expansion proportional to DBNet distance ratio (area * unclip / perimeter)
            const float bw = static_cast<float>(maxX - minX + 1);
            const float bh = static_cast<float>(maxY - minY + 1);
            const float area = bw * bh;
            const float perimeter = 2.0f * (bw + bh);
            const float pad = perimeter > 0.0f ? (area * (unclipRatio - 1.0f) / perimeter) : 0.0f;

            const int ox0 = std::clamp(static_cast<int>(std::floor((minX - pad) * scaleX)), 0, origW - 1);
            const int oy0 = std::clamp(static_cast<int>(std::floor((minY - pad) * scaleY)), 0, origH - 1);
            const int ox1 = std::clamp(static_cast<int>(std::ceil((maxX + 1 + pad) * scaleX)), ox0 + 1, origW);
            const int oy1 = std::clamp(static_cast<int>(std::ceil((maxY + 1 + pad) * scaleY)), oy0 + 1, origH);

            if ((ox1 - ox0) < kMinBoxSizePx || (oy1 - oy0) < kMinBoxSizePx) continue;
            boxes.push_back(CandidateBox{ox0, oy0, ox1, oy1, meanScore});
        }
    }

    // Reading order: top-to-bottom (grouped loosely by line height), then left-to-right.
    std::sort(boxes.begin(), boxes.end(), [](const CandidateBox& a, const CandidateBox& b) {
        const int lineBucketA = a.y0 / 16;
        const int lineBucketB = b.y0 / 16;
        if (lineBucketA != lineBucketB) return lineBucketA < lineBucketB;
        return a.x0 < b.x0;
    });

    return boxes;
}

std::pair<std::string, float> PpOcrEngine::ctcGreedyDecode(
    const float* logits,
    int timeSteps,
    int numClasses,
    int rowStrideFloats
) const {
    std::string out;
    int prevIndex = -1;
    double scoreSum = 0.0;
    int charCount = 0;

    for (int t = 0; t < timeSteps; ++t) {
        const float* row = logits + static_cast<size_t>(t) * rowStrideFloats;
        int bestIdx = 0;
        float bestVal = row[0];
        for (int c = 1; c < numClasses; ++c) {
            if (row[c] > bestVal) {
                bestVal = row[c];
                bestIdx = c;
            }
        }

        if (bestIdx != 0 && bestIdx != prevIndex) {
            if (bestIdx < static_cast<int>(keys_.size())) {
                out += keys_[bestIdx];
                scoreSum += bestVal;
                ++charCount;
            }
        }
        prevIndex = bestIdx;
    }

    const float avgConf = charCount > 0 ? static_cast<float>(scoreSum / charCount) : 0.0f;
    return {out, avgConf};
}

std::vector<TextBoxResult> PpOcrEngine::recognizeRgba(
    const uint8_t* rgbaPixels,
    int width,
    int height,
    int strideBytes,
    int maxSideLen
) const {
#if GLIMPSE_HAS_NCNN
    if (!initialized_ || rgbaPixels == nullptr || width <= 0 || height <= 0) {
        return {};
    }

    // 1. Scale detection input directly from RGBA AndroidBitmap via NEON-optimized ncnn resize.
    const int safeMax = std::clamp(maxSideLen, 320, 1280);
    const int maxDim = std::max(width, height);
    const float ratio = maxDim > safeMax ? static_cast<float>(safeMax) / static_cast<float>(maxDim) : 1.0f;
    const int detW = std::max(32, static_cast<int>(std::round(width * ratio / 32.0f)) * 32);
    const int detH = std::max(32, static_cast<int>(std::round(height * ratio / 32.0f)) * 32);

    ncnn::Mat detIn = ncnn::Mat::from_pixels_resize(
        rgbaPixels,
        ncnn::Mat::PIXEL_RGBA2RGB,
        width,
        height,
        strideBytes,
        detW,
        detH
    );

    // PP-OCR DBNet ImageNet normalization: (pixel / 255 - mean) / std
    const float detMean[3] = {0.485f * 255.0f, 0.456f * 255.0f, 0.406f * 255.0f};
    const float detNorm[3] = {1.0f / (0.229f * 255.0f), 1.0f / (0.224f * 255.0f), 1.0f / (0.225f * 255.0f)};
    detIn.substract_mean_normalize(detMean, detNorm);

    ncnn::Extractor detEx = detNet_.create_extractor();
    if (detEx.input("in0", detIn) != 0) {
        LOGE("Failed to set detection input blob 'in0'.");
        return {};
    }
    ncnn::Mat detOut;
    if (detEx.extract("out0", detOut) != 0 || detOut.empty()) {
        LOGE("Detection forward pass failed (expected input/output blob names: in0/out0).");
        return {};
    }

    // Copy row-by-row via row(y) so row alignment/padding in ncnn::Mat is handled safely.
    const int mapW = detOut.w;
    const int mapH = detOut.h;
    std::vector<float> probMap(static_cast<size_t>(mapW) * mapH);
    const ncnn::Mat detPlane = detOut.dims == 3 ? detOut.channel(0) : detOut;
    for (int y = 0; y < mapH; ++y) {
        const float* srcRow = detPlane.row(y);
        std::copy_n(srcRow, mapW, probMap.data() + static_cast<size_t>(y) * mapW);
    }

    const auto boxes = decodeDbNetProbMap(
        probMap.data(),
        mapW,
        mapH,
        width,
        height
    );

    std::vector<TextBoxResult> results;
    results.reserve(boxes.size());

    const float recMean[3] = {127.5f, 127.5f, 127.5f};
    const float recNorm[3] = {1.0f / 127.5f, 1.0f / 127.5f, 1.0f / 127.5f};

    for (const auto& box : boxes) {
        // Small padding prevents clipping leading/trailing glyphs during line recognition.
        const int cx0 = std::clamp(box.x0 - kCropPaddingPx, 0, width - 1);
        const int cy0 = std::clamp(box.y0 - kCropPaddingPx, 0, height - 1);
        const int cx1 = std::clamp(box.x1 + kCropPaddingPx, cx0 + 1, width);
        const int cy1 = std::clamp(box.y1 + kCropPaddingPx, cy0 + 1, height);
        const int roiw = cx1 - cx0;
        const int roih = cy1 - cy0;
        const float aspect = static_cast<float>(roiw) / static_cast<float>(std::max(1, roih));
        const int recW = std::clamp(static_cast<int>(std::ceil(aspect * kRecTargetHeight)), kRecMinWidth, kRecMaxWidth);

        ncnn::Mat recIn = ncnn::Mat::from_pixels_roi_resize(
            rgbaPixels,
            ncnn::Mat::PIXEL_RGBA2RGB,
            width,
            height,
            strideBytes,
            cx0,
            cy0,
            roiw,
            roih,
            recW,
            kRecTargetHeight
        );
        recIn.substract_mean_normalize(recMean, recNorm);

        ncnn::Extractor recEx = recNet_.create_extractor();
        if (recEx.input("in0", recIn) != 0) {
            continue;
        }
        ncnn::Mat recOut;
        if (recEx.extract("out0", recOut) != 0 || recOut.empty()) {
            continue;
        }

        // Handle both 2D (T, C) and 3D (1, T, C) recognition output mats safely via row(t).
        const ncnn::Mat recPlane = recOut.dims == 3 ? recOut.channel(0) : recOut;
        const int timeSteps = recPlane.h;
        const int numClasses = recPlane.w;
        if (timeSteps <= 0 || numClasses <= 0) {
            continue;
        }

        std::vector<float> logits(static_cast<size_t>(timeSteps) * numClasses);
        for (int t = 0; t < timeSteps; ++t) {
            const float* srcRow = recPlane.row(t);
            std::copy_n(srcRow, numClasses, logits.data() + static_cast<size_t>(t) * numClasses);
        }

        auto [text, confidence] = ctcGreedyDecode(
            logits.data(),
            timeSteps,
            numClasses,
            numClasses
        );
        if (text.empty()) continue;

        results.push_back(TextBoxResult{
            .text = std::move(text),
            .left = static_cast<float>(box.x0) / static_cast<float>(width),
            .top = static_cast<float>(box.y0) / static_cast<float>(height),
            .right = static_cast<float>(box.x1) / static_cast<float>(width),
            .bottom = static_cast<float>(box.y1) / static_cast<float>(height),
            .confidence = std::clamp(confidence, 0.0f, 1.0f),
        });
    }

    return results;
#else
    (void)rgbaPixels;
    (void)width;
    (void)height;
    (void)strideBytes;
    (void)maxSideLen;
    return {};
#endif
}

} // namespace glimpse::ocr
