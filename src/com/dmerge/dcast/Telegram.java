package com.dmerge.dcast;

import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

/** 텔레그램 Bot API 최소 클라이언트 (받기: getUpdates 롱폴링, 보내기: sendMessage). */
final class Telegram {
  static final int MAX = 4000; // 텔레그램 한 메시지 한도 4096자

  static JSONObject call(String token, String method, JSONObject body, int timeoutSec) throws Exception {
    HttpURLConnection c = (HttpURLConnection) new URL("https://api.telegram.org/bot" + token + "/" + method).openConnection();
    c.setConnectTimeout(15000);
    c.setReadTimeout((timeoutSec + 15) * 1000);
    c.setRequestMethod("POST");
    c.setDoOutput(true);
    c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
    try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
    int code = c.getResponseCode();
    InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
    ByteArrayOutputStream buf = new ByteArrayOutputStream();
    byte[] b = new byte[8192];
    for (int n; in != null && (n = in.read(b)) > 0; ) buf.write(b, 0, n);
    JSONObject r = new JSONObject(buf.toString("UTF-8"));
    if (!r.optBoolean("ok")) throw new Exception(method + " 실패: " + r.optString("description"));
    return r;
  }

  static JSONArray updates(String token, long offset) throws Exception {
    JSONObject b = new JSONObject().put("offset", offset).put("timeout", 50)
        .put("allowed_updates", new JSONArray().put("message"));
    return call(token, "getUpdates", b, 50).getJSONArray("result");
  }

  /** 긴 글은 나눠 보낸다. 실패해도 예외를 던지지 않고 로그만 남긴다. */
  static void send(String token, long chatId, String text) {
    if (token.isEmpty() || chatId == 0) { Log.i(Driver.TAG, "[out] " + text); return; }
    for (int i = 0; i < text.length(); i += MAX) {
      String part = text.substring(i, Math.min(text.length(), i + MAX));
      try {
        call(token, "sendMessage", new JSONObject().put("chat_id", chatId).put("text", part)
            .put("disable_web_page_preview", true), 15);
      } catch (Exception e) {
        Log.w(Driver.TAG, "send fail: " + e.getMessage());
      }
    }
  }

  static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

  /** 말풍선 모양: 구분선 + 머리말(굵게) + 본문 인용 블록(왼쪽 막대로 메시지 범위가 보임). HTML이 거부되면 평문으로 */
  static String card(String header, String body) {
    String b = esc(body).replaceFirst("^\\[요약\\]", "<b>[요약]</b>");
    return "━━━━━━━━━━━━━━\n" + (header.isEmpty() ? "" : header + "\n") + "<blockquote>" + b + "</blockquote>";
  }

  static void sendCard(String token, long chatId, String header, String body) {
    if (token.isEmpty() || chatId == 0) { Log.i(Driver.TAG, "[out] " + body); return; }
    int step = 3500; // 태그·머리말 몫을 남긴다
    for (int i = 0; i < body.length(); i += step) {
      String part = body.substring(i, Math.min(body.length(), i + step));
      try {
        call(token, "sendMessage", new JSONObject().put("chat_id", chatId).put("text", card(i == 0 ? header : "", part))
            .put("parse_mode", "HTML").put("disable_web_page_preview", true), 15);
      } catch (Exception e) {
        Log.w(Driver.TAG, "card fail, 평문으로: " + e.getMessage());
        send(token, chatId, part);
      }
    }
  }

  static void typing(String token, long chatId) {
    if (token.isEmpty() || chatId == 0) return;
    try { call(token, "sendChatAction", new JSONObject().put("chat_id", chatId).put("action", "typing"), 10); }
    catch (Exception ignored) {}
  }
}
