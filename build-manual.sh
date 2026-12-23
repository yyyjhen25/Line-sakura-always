#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
TOOLS="${TOOLS:-$HOME/workspace/tools}"
JAVA_HOME="${JAVA_HOME:-$TOOLS/jdk17}"
ANDROID_HOME="${ANDROID_HOME:-$TOOLS/android-sdk}"
export JAVA_HOME ANDROID_HOME
export PATH="$JAVA_HOME/bin:$PATH"
ANDROID_JAR="$ANDROID_HOME/platforms/android-35/android.jar"
BUILD_TOOLS="$ANDROID_HOME/build-tools/35.0.0"
BUILD="$ROOT/build/manual"
VERSION_NAME="${VERSION_NAME:-1.0.0}"
VERSION_CODE="${VERSION_CODE:-36}"
OUT="$ROOT/SakuraAlways-$VERSION_NAME-npatch.apk"

rm -rf "$BUILD"
mkdir -p "$BUILD/classes" "$BUILD/dex" "$BUILD/api"

# libxposed API is compile-only; the framework provides it at runtime.
curl -fsSL -o "$BUILD/api/api-102.0.0.aar" \
  https://repo1.maven.org/maven2/io/github/libxposed/api/102.0.0/api-102.0.0.aar
unzip -q -o "$BUILD/api/api-102.0.0.aar" -d "$BUILD/api/aar"

# DexKit 2.3.1 probe (1.6.8): runtime dependency, bundled into the dex plus
# lib/<abi>/libdexkit.so. DexKit is Apache-2.0 (core LGPL-3.0); flatbuffers
# and kotlin-stdlib are its runtime deps. libdexkit.so only needs system libs
# (no libc++_shared), so the dev.rikka cxx AAR is not bundled.
DEXKIT_VERSION="2.3.1"
curl -fsSL -o "$BUILD/api/dexkit-$DEXKIT_VERSION.aar" \
  "https://repo1.maven.org/maven2/org/luckypray/dexkit/$DEXKIT_VERSION/dexkit-$DEXKIT_VERSION.aar"
unzip -q -o "$BUILD/api/dexkit-$DEXKIT_VERSION.aar" -d "$BUILD/api/dexkit"
curl -fsSL -o "$BUILD/api/flatbuffers-java-23.5.26.jar" \
  https://repo1.maven.org/maven2/com/google/flatbuffers/flatbuffers-java/23.5.26/flatbuffers-java-23.5.26.jar
curl -fsSL -o "$BUILD/api/kotlin-stdlib-1.9.24.jar" \
  https://repo1.maven.org/maven2/org/jetbrains/kotlin/kotlin-stdlib/1.9.24/kotlin-stdlib-1.9.24.jar
DEXKIT_CP="$BUILD/api/dexkit/classes.jar:$BUILD/api/flatbuffers-java-23.5.26.jar:$BUILD/api/kotlin-stdlib-1.9.24.jar"

mapfile -t SOURCES < <(find "$ROOT/app/src/main/java" -name '*.java' | sort)
"$JAVA_HOME/bin/javac" \
  -encoding UTF-8 \
  -source 17 -target 17 \
  -cp "$ANDROID_JAR:$BUILD/api/aar/classes.jar:$DEXKIT_CP" \
  -d "$BUILD/classes" \
  "${SOURCES[@]}"

mapfile -t CLASSES < <(find "$BUILD/classes" -name '*.class' | sort)
"$BUILD_TOOLS/d8" \
  --lib "$ANDROID_JAR" \
  --min-api 26 \
  --output "$BUILD/dex" \
  "${CLASSES[@]}" \
  "$BUILD/api/dexkit/classes.jar" \
  "$BUILD/api/flatbuffers-java-23.5.26.jar" \
  "$BUILD/api/kotlin-stdlib-1.9.24.jar"
ls -lh "$BUILD/dex"

sed 's/<manifest /<manifest package="tw.yuzhen.sakuraalways" /' \
  "$ROOT/app/src/main/AndroidManifest.xml" > "$BUILD/AndroidManifest.xml"

"$BUILD_TOOLS/aapt2" compile \
  --dir "$ROOT/app/src/main/res" \
  -o "$BUILD/compiled-res.zip"

"$BUILD_TOOLS/aapt2" link \
  -I "$ANDROID_JAR" \
  --manifest "$BUILD/AndroidManifest.xml" \
  "$BUILD/compiled-res.zip" \
  --min-sdk-version 26 \
  --target-sdk-version 35 \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" \
  -o "$BUILD/unsigned.apk"

python3 - "$BUILD/unsigned.apk" "$BUILD/dex" "$ROOT/app/src/main/resources" \
  "$BUILD/api/dexkit/jni" <<'PY'
import pathlib
import sys
import zipfile

apk = pathlib.Path(sys.argv[1])
dex_dir = pathlib.Path(sys.argv[2])
resources = pathlib.Path(sys.argv[3])
jni_dir = pathlib.Path(sys.argv[4])
with zipfile.ZipFile(apk, "a", compression=zipfile.ZIP_DEFLATED) as z:
    # All dex files (DexKit + kotlin-stdlib may push past one dex).
    for dex in sorted(dex_dir.glob("classes*.dex")):
        z.write(dex, dex.name)
    for path in sorted(resources.rglob("*")):
        if path.is_file():
            z.write(path, path.relative_to(resources).as_posix())
    # Native libs stored uncompressed so zipalign -p can page-align them and
    # Android/NPatch can load them straight from the APK if supported.
    for abi in ("arm64-v8a", "armeabi-v7a"):
        so = jni_dir / abi / "libdexkit.so"
        if so.is_file():
            z.write(so, f"lib/{abi}/libdexkit.so",
                    compress_type=zipfile.ZIP_STORED)
PY

"$BUILD_TOOLS/zipalign" -p -f 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"

# Reuse one persistent keystore so new versions install over old ones instead of
# failing with a signature mismatch. The first keystore was preserved from the
# 0.1.1 build, so 0.2.0 updates it in place.
KEYSTORE="$ROOT/signing/sakura-debug.keystore"
mkdir -p "$ROOT/signing"
if [[ ! -f "$KEYSTORE" ]]; then
  "$JAVA_HOME/bin/keytool" -genkeypair \
    -keystore "$KEYSTORE" \
    -storepass android \
    -keypass android \
    -alias androiddebugkey \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null
fi

"$BUILD_TOOLS/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-pass pass:android \
  --key-pass pass:android \
  --out "$OUT" \
  "$BUILD/aligned.apk"

"$BUILD_TOOLS/apksigner" verify --verbose "$OUT"
sha256sum "$OUT"
ls -lh "$OUT"
