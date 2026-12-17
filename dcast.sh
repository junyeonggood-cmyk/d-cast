#!/bin/bash
# PC에서 D-Cast 다루기 (USB 디버깅 연결 상태에서)
#   bash dcast.sh config dcast.config.json   설정 넣기(토큰·주인 ID 등, 파일은 git에 안 올라감)
#   bash dcast.sh ask "@그록 오늘 뉴스"       단톡방에 쓴 것처럼 시험
#   bash dcast.sh status                     상태
#   bash dcast.sh stats [reset]              사용량 보기(reset: 비우기)
#   bash dcast.sh check                      비서 앱 연결 점검(약 1분, 글은 보내지 않음)
#   bash dcast.sh log                        중계 기록 보기(Ctrl+C로 끝)
set -euo pipefail
export MSYS_NO_PATHCONV=1
ADB="${ADB:-adb}"
command -v "$ADB" >/dev/null || ADB="$(ls /c/Users/*/AppData/Local/Microsoft/WinGet/Packages/Google.PlatformTools*/platform-tools/adb.exe | head -1)"
P=com.dmerge.dcast
R="$P/.ControlReceiver"
case "${1:-status}" in
  config) "$ADB" shell am broadcast -n "$R" -a $P.CONFIG --es b64 "$(base64 -w0 < "$2")" >/dev/null && echo "설정 넣음" ;;
  ask)    "$ADB" shell am broadcast -n "$R" -a $P.ASK --es text "'${2//\'/}'" >/dev/null && echo "보냄" ;;
  status) "$ADB" logcat -c; "$ADB" shell am broadcast -n "$R" -a $P.STATUS >/dev/null; sleep 1; "$ADB" logcat -d -s Relay:I -v raw ;;
  stats)  "$ADB" logcat -c; "$ADB" shell am broadcast -n "$R" -a $P.STATS --es do "${2:-}" >/dev/null; sleep 1; "$ADB" logcat -d -s Relay:I -v raw ;;
  check)  "$ADB" logcat -c; "$ADB" shell am broadcast -n "$R" -a $P.CHECK >/dev/null; echo "점검 중…"; for i in $(seq 1 120); do sleep 2; "$ADB" logcat -d -s Relay:I -v raw | grep -q "연결 점검" && break; done; "$ADB" logcat -d -s Relay:I -v raw | sed -n "/연결 점검/,\$p" ;;
  log)    "$ADB" logcat -s Relay:I -v time ;;
esac
