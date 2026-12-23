#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
# Toolchain paths are explicit and overridable; no system-wide installation is required.
export JAVA_HOME="${JAVA_HOME:-$PWD/toolchain/jdk}"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="${ANDROID_HOME:-$PWD/toolchain/sdk}"
NDK="${ANDROID_NDK_HOME:-$SDK/ndk/27.3.13750724}"
[[ -d "$NDK" ]] || NDK="$SDK/ndk/android-ndk-r27d"
CMAKE="${CMAKE_BIN:-$SDK/cmake/3.22.1/bin/cmake}"
NINJA="${NINJA_BIN:-$SDK/cmake/3.22.1/bin/ninja}"
BT="${ANDROID_BUILD_TOOLS:-$SDK/build-tools/35.0.0}"
[[ -d "$BT" ]] || BT="$SDK/build-tools/android-15"
JAR="$SDK/platforms/android-35/android.jar"
if [[ ! -d vendor/llama.cpp ]]; then
  mkdir -p vendor
  git init vendor/llama.cpp
  git -C vendor/llama.cpp remote add origin https://github.com/ggml-org/llama.cpp.git
  git -C vendor/llama.cpp fetch --depth=1 origin "$(cat LLAMA_CPP_REVISION)"
  git -C vendor/llama.cpp checkout --detach FETCH_HEAD
fi
[[ "$(git -C vendor/llama.cpp rev-parse HEAD)" = "$(cat LLAMA_CPP_REVISION)" ]] || { echo "Wrong llama.cpp revision";exit 2; }
"$CMAKE" -S app/src/main/cpp -B build-native -G Ninja -DCMAKE_MAKE_PROGRAM="$NINJA" -DCMAKE_BUILD_TYPE=Release -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 -DANDROID_STL=c++_static -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON -DLLAMA_BUILD_MTMD=OFF
"$CMAKE" --build build-native --target localchat -j "${JOBS:-4}"
mkdir -p dist build-java/classes build-java/dex build-java/apk/lib/arm64-v8a
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 -classpath "$JAR" -d build-java/classes $(find app/src/main/java -name '*.java')
"$JAVA_HOME/bin/jar" cf build-java/classes.jar -C build-java/classes .
"$BT/d8" --lib "$JAR" --min-api 26 --output build-java/dex build-java/classes.jar
"$BT/aapt2" compile --dir app/src/main/res -o build-java/res.zip
"$BT/aapt2" link -o build-java/base.apk -I "$JAR" --manifest app/src/main/AndroidManifest.xml --min-sdk-version 26 --target-sdk-version 35 -A app/src/main/assets build-java/res.zip
cp build-java/dex/classes.dex build-java/apk/classes.dex
cp build-native/liblocalchat.so build-java/apk/lib/arm64-v8a/
"$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" --strip-unneeded build-java/apk/lib/arm64-v8a/liblocalchat.so
cp build-java/base.apk build-java/unsigned.apk
(cd build-java/apk && zip -q -9 -r ../unsigned.apk classes.dex lib)
"$BT/zipalign" -P 16 -f 4 build-java/unsigned.apk build-java/aligned.apk
KEY="${LOCALCHAT_SIGNING_KEY:-$PWD/build-java/preview-signing.jks}"
if [[ ! -f "$KEY" ]]; then
 "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KEY" -storepass android -keypass android -alias openmepreview -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=OpenME Preview,O=Development"
fi
"$BT/apksigner" sign --ks "$KEY" --ks-pass pass:android --key-pass pass:android --ks-key-alias openmepreview --out dist/OpenME-0.2.0-preview-arm64.apk build-java/aligned.apk
"$BT/apksigner" verify --verbose --print-certs dist/OpenME-0.2.0-preview-arm64.apk
"$BT/aapt" dump badging dist/OpenME-0.2.0-preview-arm64.apk
sha256sum dist/OpenME-0.2.0-preview-arm64.apk > dist/OpenME-0.2.0-preview-arm64.apk.sha256
