#!/bin/bash
# Gradle 없이 빌드: 자체 점검 → aapt2 → javac → d8 → zipalign → apksigner
# 필요: JDK 17(JAVA_HOME 또는 PATH), Android SDK(ANDROID_HOME: platforms;android-36, build-tools;36.0.0)
: "${ANDROID_HOME:?ANDROID_HOME을 Android SDK 경로로 설정하세요 (set ANDROID_HOME to your Android SDK path)}"
SDK="$ANDROID_HOME"
BT="$SDK/build-tools/36.0.0"
JAR="$SDK/platforms/android-36/android.jar"
[ -n "${JAVA_HOME:-}" ] && export PATH="$(cygpath -u "$JAVA_HOME" 2>/dev/null || echo "$JAVA_HOME")/bin:$PATH"
tool() { for x in "$BT/$1.bat" "$BT/$1.exe" "$BT/$1"; do [ -e "$x" ] && { echo "$x"; return; }; done; echo "$BT/$1"; }  # Windows(.bat/.exe)·macOS·Linux
KS="${DCAST_KEYSTORE:-dcast.keystore}"; KP="${DCAST_KEYSTORE_PASS:-change-me}"   # 처음 빌드 때 이 값으로 키를 만든다
B=build
rm -rf "$B/classes" "$B/res" "$B/dex" "$B/test" && mkdir -p "$B/classes" "$B/res" "$B/dex" "$B/test" "$B/gen"

echo "== 자체 점검"
javac -encoding UTF-8 -d "$B/test" src/com/dmerge/dcast/Router.java src/com/dmerge/dcast/ReplyCollector.java test/RelayTest.java
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$B/test" RelayTest

echo "== 리소스"
"$(tool aapt2)" compile --dir res -o "$B/res/res.zip"
"$(tool aapt2)" link -o "$B/base.apk" -I "$JAR" --manifest AndroidManifest.xml \
  --min-sdk-version 31 --target-sdk-version 36 --java "$B/gen" "$B/res/res.zip"

echo "== 컴파일"
javac -encoding UTF-8 -source 11 -target 11 -Xlint:-options -classpath "$JAR" -d "$B/classes" \
  $(find src "$B/gen" -name '*.java')
"$(tool d8)" --release --min-api 31 --lib "$JAR" --output "$B/dex" $(find "$B/classes" -name '*.class')

echo "== 묶기·서명"
cp "$B/base.apk" "$B/unsigned.apk"
(cd "$B/dex" && jar uMf ../unsigned.apk classes.dex)
"$(tool zipalign)" -f 4 "$B/unsigned.apk" "$B/aligned.apk"
# 같은 키로 서명해야 업데이트 설치가 된다. 키 파일을 지우지 말 것(.gitignore)
[ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -storepass "$KP" -keypass "$KP" -alias dcast \
  -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=D-Cast" >/dev/null
"$(tool apksigner)" sign --ks "$KS" --ks-pass "pass:$KP" --out "$B/dcast.apk" "$B/aligned.apk"
echo "== 완료: $B/dcast.apk"
