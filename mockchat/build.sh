#!/bin/bash
# 시험용 가짜 비서 앱 빌드 (D-Cast build.sh와 같은 도구, 키 공유)
set -euo pipefail
cd "$(dirname "$0")"
# 필요(D-Cast과 같음): JDK 17(JAVA_HOME 또는 PATH), Android SDK(ANDROID_HOME: platforms;android-36, build-tools;36.0.0)
: "${ANDROID_HOME:?ANDROID_HOME을 Android SDK 경로로 설정하세요 (set ANDROID_HOME to your Android SDK path)}"
SDK="$ANDROID_HOME"
BT="$SDK/build-tools/36.0.0"
JAR="$SDK/platforms/android-36/android.jar"
[ -n "${JAVA_HOME:-}" ] && export PATH="$(cygpath -u "$JAVA_HOME" 2>/dev/null || echo "$JAVA_HOME")/bin:$PATH"
tool() { for x in "$BT/$1.bat" "$BT/$1.exe" "$BT/$1"; do [ -e "$x" ] && { echo "$x"; return; }; done; echo "$BT/$1"; }  # Windows(.bat/.exe)·macOS·Linux
KS="${DCAST_KEYSTORE:-../dcast.keystore}"; KP="${DCAST_KEYSTORE_PASS:-change-me}"   # 처음 빌드 때 이 값으로 키를 만든다
B=build; rm -rf "$B" && mkdir -p "$B/classes" "$B/dex"
"$(tool aapt2)" link -o "$B/unsigned.apk" -I "$JAR" --manifest AndroidManifest.xml --min-sdk-version 31 --target-sdk-version 34
javac -encoding UTF-8 -source 11 -target 11 -Xlint:-options -classpath "$JAR" -d "$B/classes" $(find src -name '*.java')
"$(tool d8)" --release --min-api 31 --lib "$JAR" --output "$B/dex" $(find "$B/classes" -name '*.class')
(cd "$B/dex" && jar uMf ../unsigned.apk classes.dex)
"$(tool zipalign)" -f 4 "$B/unsigned.apk" "$B/aligned.apk"
"$(tool apksigner)" sign --ks "$KS" --ks-pass "pass:$KP" --out "$B/mockchat.apk" "$B/aligned.apk"
echo "== 완료: $B/mockchat.apk"
