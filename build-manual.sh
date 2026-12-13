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

mapfile -t SOURCES < <(find "$ROOT/app/src/main/java" -name '*.java' | sort)
"$JAVA_HOME/bin/javac" \
  -encoding UTF-8 \
  -source 17 -target 17 \
  -cp "$ANDROID_JAR:$BUILD/api/aar/classes.jar" \
  -d "$BUILD/classes" \
  "${SOURCES[@]}"

mapfile -t CLASSES < <(find "$BUILD/classes" -name '*.class' | sort)
"$BUILD_TOOLS/d8" \
  --lib "$ANDROID_JAR" \
  --min-api 26 \
  --output "$BUILD/dex" \
  "${CLASSES[@]}"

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

python3 - "$BUILD/unsigned.apk" "$BUILD/dex/classes.dex" "$ROOT/app/src/main/resources" <<'PY'
import pathlib
import sys
import zipfile

apk = pathlib.Path(sys.argv[1])
dex = pathlib.Path(sys.argv[2])
resources = pathlib.Path(sys.argv[3])
with zipfile.ZipFile(apk, "a", compression=zipfile.ZIP_DEFLATED) as z:
    z.write(dex, "classes.dex")
    for path in sorted(resources.rglob("*")):
        if path.is_file():
            z.write(path, path.relative_to(resources).as_posix())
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
