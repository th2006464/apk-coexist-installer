#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
tools="$sdk/build-tools/35.0.0"
platform="$sdk/platforms/android-35/android.jar"
if [[ ! -f "$platform" || ! -x "$tools/aapt2" ]]; then
  echo "Set ANDROID_SDK_ROOT to an SDK with Android 35 and build-tools 35.0.0." >&2
  exit 1
fi
if [[ -n "${JAVA_HOME:-}" ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
out="$PWD/build"
mkdir -p "$out/deps"
stage="$(mktemp -d "$out/stage.XXXXXXXX")"
trap 'rm -rf "$stage"' EXIT
mkdir -p "$stage/classes" "$stage/dex" "$stage/test" "$stage/fixture" "$stage/fixture-dex"

dependency() {
  local file="$out/deps/$1" checksum="$2" url="$3"
  if [[ ! -f "$file" ]]; then
    curl --fail --location --silent --show-error "$url" -o "$stage/$1"
    printf '%s  %s\n' "$checksum" "$stage/$1" | shasum -a 256 -c
    mv "$stage/$1" "$file"
  fi
  printf '%s  %s\n' "$checksum" "$file" | shasum -a 256 -c
}

dependency arsc.jar 0cc95b160ba4c731a5cadb455f32b79f4e64b4160bc5ec3e5183ea3676b385ce \
  https://github.com/REAndroid/ARSCLib/releases/download/V1.4.0/ARSCLib-1.4.0.jar
dependency apksig.jar c070ed1394629d74641aa0906f60b2ffa1ee77e6366a1f93437f59717b1aeb89 \
  https://dl.google.com/dl/android/maven2/com/android/tools/build/apksig/8.7.3/apksig-8.7.3.jar
deps="$out/deps/arsc.jar:$out/deps/apksig.jar"
source=app/src/main/java/io/github/th2006464/coexist

javac --release 8 -Xlint:-options -encoding UTF-8 -cp "$deps" -d "$stage/test" \
  "$source/CloneApk.java" tests/ManifestTest.java
javac --release 8 -Xlint:-options -encoding UTF-8 -cp "$platform" -d "$stage/fixture" tests/fixture/DemoActivity.java
jar cf "$stage/fixture.jar" -C "$stage/fixture" .
"$tools/d8" --min-api 26 --lib "$platform" --output "$stage/fixture-dex" "$stage/fixture.jar"
"$tools/aapt2" compile --dir tests/fixture/res -o "$stage/demo-res.zip"
"$tools/aapt2" link -I "$platform" --manifest tests/fixture/AndroidManifest.xml -o "$stage/demo.apk" "$stage/demo-res.zip"
(cd "$stage/fixture-dex" && zip -q "$stage/demo.apk" classes.dex)
keytool -genkeypair -keystore "$stage/test.p12" -storetype PKCS12 -storepass testing-only \
  -alias test -keyalg RSA -keysize 2048 -validity 30 -dname 'CN=APK Coexist Test'
"$tools/apksigner" sign --ks "$stage/test.p12" --ks-pass pass:testing-only --ks-key-alias test \
  --out "$out/demo.apk" "$stage/demo.apk"
java -cp "$stage/test:$deps" io.github.th2006464.coexist.ManifestTest \
  "$stage/test.p12" "$out/demo.apk" "$out/demo-coexist.apk"
"$tools/apksigner" verify "$out/demo-coexist.apk"
"$tools/zipalign" -c -P 16 4 "$out/demo-coexist.apk"
"$tools/aapt2" dump badging "$out/demo-coexist.apk" | grep "^package: name='org.example.demo.coexist'"

javac --release 8 -Xlint:-options -encoding UTF-8 -cp "$platform:$deps" -d "$stage/classes" "$source/"*.java
jar cf "$stage/app.jar" -C "$stage/classes" .
"$tools/d8" --min-api 26 --lib "$platform" --output "$stage/dex" "$stage/app.jar" "$out/deps/arsc.jar" "$out/deps/apksig.jar"
"$tools/aapt2" compile --dir app/src/main/res -o "$stage/resources.zip"
"$tools/aapt2" link -I "$platform" --manifest app/src/main/AndroidManifest.xml \
  -o "$stage/base.apk" "$stage/resources.zip"
(cd "$stage/dex" && zip -q "$stage/base.apk" classes*.dex)
"$tools/zipalign" -f 4 "$stage/base.apk" "$stage/aligned.apk"

if [[ -n "${COEXIST_KEYSTORE:-}" && -n "${COEXIST_KEYPASS_FILE:-}" ]]; then
  keys="$COEXIST_KEYSTORE"
  pass="file:$COEXIST_KEYPASS_FILE"
  alias=coexist-release
else
  keys="$out/debug.p12"
  pass=pass:android
  alias=coexist-debug
  if [[ ! -f "$keys" ]]; then
    keytool -genkeypair -keystore "$keys" -storetype PKCS12 -storepass android \
      -alias "$alias" -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=APK Coexist Debug'
  fi
fi
"$tools/apksigner" sign --ks "$keys" --ks-pass "$pass" --ks-key-alias "$alias" \
  --out "$stage/signed.apk" "$stage/aligned.apk"
"$tools/apksigner" verify "$stage/signed.apk"
mv "$stage/signed.apk" "$out/apk-coexist-installer.apk"
printf '%s\n' "$out/apk-coexist-installer.apk"
