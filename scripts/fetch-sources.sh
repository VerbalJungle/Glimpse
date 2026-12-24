#!/usr/bin/env bash
set -euo pipefail

# Downloads pure upstream SOURCE CODE (no prebuilt binaries) for F-Droid-ready
# source-only CMake builds of Tencent/ncnn and zxing-cpp.
#
# Usage:
#   ./scripts/fetch-sources.sh [--force]

FORCE=0
for arg in "$@"; do
    case "$arg" in
        --force)
            FORCE=1
            ;;
        *)
            echo "Unknown argument: $arg" >&2
            exit 1
            ;;
    esac
done

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
THIRD_PARTY_DIR="${ROOT_DIR}/third_party"

NCNN_TAG="20261020"
ZXING_TAG="v3.0.2"

fetch_repo() {
    local name="$1"
    local repo_url="$2"
    local tag="$3"
    local dest="${THIRD_PARTY_DIR}/${name}"

    if [[ -f "${dest}/CMakeLists.txt" && "${FORCE}" -eq 0 ]]; then
        echo "${name} (${tag}) already present at ${dest}; skipping (use --force to re-fetch)."
        return 0
    fi

    rm -rf "${dest}"
    mkdir -p "${THIRD_PARTY_DIR}"
    echo "Cloning ${name} @ ${tag} (shallow source-only) ..."
    git clone --depth 1 --branch "${tag}" "${repo_url}" "${dest}"
}

fetch_repo "ncnn" "https://github.com/Tencent/ncnn.git" "${NCNN_TAG}"
fetch_repo "zxing-cpp" "https://github.com/zxing-cpp/zxing-cpp.git" "${ZXING_TAG}"

echo "Done. Upstream sources ready under ${THIRD_PARTY_DIR}."
