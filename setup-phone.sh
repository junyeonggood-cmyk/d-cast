#!/bin/bash
# 전용 안드로이드 폰에 D-Cast 설치 + 필요한 권한 켜기 (USB 디버깅 연결 상태에서)
#   bash setup-phone.sh            D-Cast 설치·권한
#   bash setup-phone.sh --mock     시험용 가짜 비서도 설치
set -euo pipefail
cd "$(dirname "$0")"
export MSYS_NO_PATHCONV=1
ADB="${ADB:-adb}"
command -v "$ADB" >/dev/null || ADB="$(ls /c/Users/*/AppData/Local/Microsoft/WinGet/Packages/Google.PlatformTools*/platform-tools/adb.exe | head -1)"
P=com.dmerge.dcast
"$ADB" install -r build/dcast.apk
[ "${1:-}" = "--mock" ] && "$ADB" install -r mockchat/build/mockchat.apk

# 화면 조작(접근성) — 기존 목록에 덧붙임
A="$P/$P.Driver"
CUR="$("$ADB" shell settings get secure enabled_accessibility_services | tr -d '\r')"
case "$CUR" in *"$A"*) ;; null|"") "$ADB" shell settings put secure enabled_accessibility_services "$A" ;; *) "$ADB" shell settings put secure enabled_accessibility_services "$CUR:$A" ;; esac
"$ADB" shell settings put secure accessibility_enabled 1
# 비서 앱 알림 감지
"$ADB" shell cmd notification allow_listener "$P/$P.NotifWatcher"
"$ADB" shell pm grant "$P" android.permission.POST_NOTIFICATIONS || true
# 배터리 최적화 예외 + 백그라운드 실행 허용 (삼성 절전에 꺼지지 않게)
"$ADB" shell dumpsys deviceidle whitelist +"$P" >/dev/null
"$ADB" shell cmd appops set "$P" RUN_ANY_IN_BACKGROUND allow
"$ADB" shell am start -n "$P/.MainActivity" >/dev/null
echo "설치·권한 완료. 상태: bash dcast.sh status"
