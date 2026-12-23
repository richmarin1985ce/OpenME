#!/usr/bin/env bash
# Create a separate installable preview from the already-built 0.3 native library/classes.
# This avoids forcing uninstall of earlier preview packages with different certs.
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA_HOME:-$PWD/toolchain/jdk}"; export PATH="$JAVA_HOME/bin:$PATH"
SDK="${ANDROID_HOME:-$PWD/toolchain/sdk}"
BT="${ANDROID_BUILD_TOOLS:-$SDK/build-tools/35.0.0}"; [[ -d "$BT" ]] || BT="$SDK/build-tools/android-15"
JAR="$SDK/platforms/android-35/android.jar"
[[ -f build-java/apk/classes.dex && -f build-java/apk/lib/arm64-v8a/liblocalchat.so ]] || { echo "Run build-apk.sh first";exit 1; }
sed -e 's/package="org.openme.app"/package="org.openme.responsive.preview"/' -e 's/android:label="OpenME"/android:label="OpenME Responsive Preview"/' -e 's/android:name=".OpenMEActivity"/android:name="org.openme.app.OpenMEActivity"/' app/src/main/AndroidManifest.xml >build-java/coexist-manifest.xml
"$BT/aapt2" link -o build-java/coexist-base.apk -I "$JAR" --manifest build-java/coexist-manifest.xml --min-sdk-version 26 --target-sdk-version 35 -A app/src/main/assets build-java/res.zip
cp build-java/coexist-base.apk build-java/coexist-unsigned.apk
(cd build-java/apk && zip -q -9 -r ../coexist-unsigned.apk classes.dex lib)
"$BT/zipalign" -P 16 -f 4 build-java/coexist-unsigned.apk build-java/coexist-aligned.apk
KEY="${LOCALCHAT_SIGNING_KEY:-$PWD/build-java/preview-signing.jks}"
"$BT/apksigner" sign --ks "$KEY" --ks-pass pass:android --key-pass pass:android --ks-key-alias openmepreview --out dist/OpenME-0.3.0-responsive-coexist-arm64.apk build-java/coexist-aligned.apk
"$BT/apksigner" verify --verbose dist/OpenME-0.3.0-responsive-coexist-arm64.apk
"$BT/aapt" dump badging dist/OpenME-0.3.0-responsive-coexist-arm64.apk | head -16
sha256sum dist/OpenME-0.3.0-responsive-coexist-arm64.apk >dist/OpenME-0.3.0-responsive-coexist-arm64.apk.sha256
