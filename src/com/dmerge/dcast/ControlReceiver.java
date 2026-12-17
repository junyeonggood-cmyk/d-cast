package com.dmerge.dcast;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Base64;
import android.util.Log;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/**
 * PC(adb)에서만 보내는 설정·시험 명령. 매니페스트에서 DUMP 권한을 요구해 다른 앱은 못 보낸다.
 *   CONFIG --es b64 <설정 JSON base64>   설정 합치기(토큰·주인 ID 등)
 *   ASK    --es text "<메시지>"           단톡방에 사용자가 쓴 것처럼 처리
 *   STATUS                               상태를 logcat(태그 Relay)에 출력
 *   STATS                                사용량을 logcat에 출력
 *   CHECK                                비서 앱 연결 점검(글은 보내지 않음), 결과는 logcat
 */
public class ControlReceiver extends BroadcastReceiver {
  @Override public void onReceive(Context c, Intent i) {
    String act = i.getAction() == null ? "" : i.getAction();
    RelayService s = RelayService.I;
    try {
      if (act.endsWith(".CONFIG")) {
        String json = new String(Base64.decode(i.getStringExtra("b64"), Base64.DEFAULT), StandardCharsets.UTF_8);
        Config cfg = s != null ? s.cfg : new Config(c);
        cfg.merge(new JSONObject(json));
        if (s != null) s.restartPoller();
        Log.i(Driver.TAG, "config merged");
      } else if (s == null) {
        RelayService.start(c);
        Log.w(Driver.TAG, "service was down; started. retry");
      } else if (act.endsWith(".ASK")) {
        s.userSays(i.getStringExtra("text"));
      } else if (act.endsWith(".STATUS")) {
        Log.i(Driver.TAG, "status\n" + s.status());
      } else if (act.endsWith(".STATS")) {
        if ("reset".equals(i.getStringExtra("do"))) { s.stats.reset(); Log.i(Driver.TAG, "사용량 기록을 비움"); }
        else Log.i(Driver.TAG, s.stats.report(s.cfg.agents()));
      } else if (act.endsWith(".CHECK")) {
        s.checkAll(false);
      }
    } catch (Exception e) {
      Log.e(Driver.TAG, "control " + act, e);
    }
  }
}
