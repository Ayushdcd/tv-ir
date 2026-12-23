#!/usr/bin/env bash
# Usage: ./build.sh samsung-remote|bpl-remote
# Needs a JDK, aapt, zipalign, apksigner and dalvik-exchange (or d8), plus an android.jar (API 23+).
# Ubuntu: sudo apt install default-jdk aapt zipalign apksigner dalvik-exchange android-sdk-platform-23
set -euo pipefail
app=${1:?usage: ./build.sh samsung-remote|bpl-remote}
root=$(cd "$(dirname "$0")" && pwd)
jar=${ANDROID_JAR:-$(find /usr/lib/android-sdk -name android.jar 2>/dev/null | head -1)}
[ -f "$jar" ] || { echo "Set ANDROID_JAR to the path of android.jar"; exit 1; }
ks=${KEYSTORE:-$root/release.jks}
pass=${KEYSTORE_PASS:-android}
[ -f "$ks" ] || keytool -genkeypair -keystore "$ks" -storepass "$pass" -keypass "$pass" -alias k \
  -keyalg RSA -keysize 2048 -validity 10000 -dname CN=TvRemote
out=$root/build/$app
rm -rf "$out"; mkdir -p "$out/obj"
javac -nowarn -source 8 -target 8 -bootclasspath "$jar" -sourcepath "$root/stubs" -implicit:none -d "$out/obj" $(find "$root/$app/src" -name '*.java')
if command -v d8 >/dev/null; then
  d8 --min-api 21 --lib "$jar" --output "$out" $(find "$out/obj" -name '*.class')
else
  dalvik-exchange --dex --min-sdk-version=21 --output="$out/classes.dex" "$out/obj"
fi
aapt package -f -0 arsc -M "$root/$app/AndroidManifest.xml" -I "$jar" -F "$out/unaligned.apk"
(cd "$out" && aapt add unaligned.apk classes.dex >/dev/null)
zipalign -f 4 "$out/unaligned.apk" "$out/aligned.apk"
apksigner sign --ks "$ks" --ks-pass "pass:$pass" --out "$out/$app.apk" "$out/aligned.apk"
echo "Built $out/$app.apk"
