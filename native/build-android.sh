#!/usr/bin/env bash
# Builds the renderer for Android (arm64) and installs android-arm64/libprismrt.so into the jar's resources. Experimental.
# Requires the Android SDK (ANDROID_HOME) with an NDK 28 or newer and its CMake, the Vulkan SDK, and shaderc built for
# Android: SHADERC_ANDROID is a folder with include/ and lib/libshaderc_combined.a (docs/dev/android.md).
set -euo pipefail

SRC="$(cd "$(dirname "$0")" && (pwd -W 2>/dev/null || pwd))"
BUILD_DIR="${RADIANTE_BUILD_DIR:-$SRC/build/android-release}"
NDK="${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/28.0.12674087}"
NINJA="$ANDROID_HOME/cmake/3.22.1/bin/ninja"
CMAKE_BIN="${ANDROID_CMAKE:-$(dirname "$(command -v cmake)")}"
: "${SHADERC_ANDROID:?folder with shaderc built for Android}"

"$CMAKE_BIN/cmake" -S "$SRC" -B "$BUILD_DIR" -G Ninja "-DCMAKE_MAKE_PROGRAM=$NINJA" \
    "-DCMAKE_TOOLCHAIN_FILE=$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a \
    -DANDROID_PLATFORM=android-29 -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=Release \
    -DPRISM_ENABLE_NRD=OFF -DCMAKE_POLICY_VERSION_MINIMUM=3.5 -DPRISM_ENABLE_FFX_UPSCALER=OFF -DPRISM_ENABLE_XESS=OFF -DUSE_AMD=ON \
    "-DSHADERC_INCLUDE_DIR=$SHADERC_ANDROID/include" \
    "-DSHADERC_LIBRARY=$SHADERC_ANDROID/lib/libshaderc_combined.a" "$@"
"$CMAKE_BIN/cmake" --build "$BUILD_DIR" -j "$(nproc)"
"$CMAKE_BIN/cmake" --install "$BUILD_DIR"

# The build folder keeps the library with its symbols, to read a crash's addresses with; the jar takes it without.
for host in "$NDK"/toolchains/llvm/prebuilt/*; do STRIP="$host/bin/llvm-strip"; done
"$STRIP" --strip-unneeded "$SRC/../common/src/main/resources/radiante-native/android-arm64/libprismrt.so"
