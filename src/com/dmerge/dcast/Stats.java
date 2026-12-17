package com.dmerge.dcast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import org.json.JSONObject;

/**
 * 비서별 이용 통계. 비서 앱은 실제 토큰 수를 알려 주지 않으므로 오간 글자 수로 어림한다(Router.tokens).
 * 설정 JSON의 "stats"에 저장되어 재시작해도 남는다.
 *   stats.<id> = { day, today:{n,ok,late,fail,out,in,ms}, total:{…}, last, err, errAt, limitAt, health, healthAt }
 *   n 요청, ok 끝까지 받은 답, late 시간 안에 안 끝난 답, fail 실패, out 보낸 토큰, in 받은 토큰, ms 응답 시간 합
 */
final class Stats {
  static final String[] KEYS = {"n", "ok", "late", "fail", "out", "in", "ms"};
  private final Config cfg;

  Stats(Config cfg) { this.cfg = cfg; }

  static String today() { return new SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).format(new Date()); }

  /** 비서 하나의 통계. 날짜가 바뀌었으면 오늘 값을 비운다. */
  synchronized JSONObject of(String id) {
    try {
      JSONObject all = cfg.json.optJSONObject("stats");
      if (all == null) { all = new JSONObject(); cfg.json.put("stats", all); }
      JSONObject s = all.optJSONObject(id);
      if (s == null) { s = new JSONObject(); all.put(id, s); }
      if (!today().equals(s.optString("day"))) { s.put("day", today()); s.put("today", new JSONObject()); }
      if (s.optJSONObject("total") == null) s.put("total", new JSONObject());
      return s;
    } catch (Exception e) { return new JSONObject(); }
  }

  private synchronized void add(String id, String key, long v) {
    JSONObject s = of(id);
    try {
      for (String part : new String[]{"today", "total"}) {
        JSONObject o = s.getJSONObject(part);
        o.put(key, o.optLong(key) + v);
      }
      s.put("last", System.currentTimeMillis());
    } catch (Exception ignored) {}
    save();
  }

  private synchronized void set(String id, String key, Object v) {
    try { of(id).put(key, v); } catch (Exception ignored) {}
    save();
  }

  private void save() { cfg.put("stats", cfg.json.opt("stats")); }

  void request(String id) { add(id, "n", 1); }
  void sent(String id, String prompt) { add(id, "out", Router.tokens(prompt)); }

  void replied(String id, String reply, long ms, boolean done) {
    add(id, done ? "ok" : "late", 1);
    add(id, "in", Router.tokens(reply));
    if (done) add(id, "ms", ms);
    if (done) set(id, "health", "정상");
  }

  /** 나중에 거둔 답(이어서 온 답) */
  void harvested(String id, String reply) { add(id, "in", Router.tokens(reply)); }

  void failed(String id, String why) {
    add(id, "fail", 1);
    set(id, "err", why);
    set(id, "errAt", System.currentTimeMillis());
  }

  void limit(String id) { set(id, "limitAt", System.currentTimeMillis()); }
  void health(String id, String h) { set(id, "health", h); set(id, "healthAt", System.currentTimeMillis()); }

  synchronized void reset() { cfg.put("stats", new JSONObject()); }

  // ---------- 보여 주기 ----------

  static String hhmm(long t) { return t == 0 ? "" : new SimpleDateFormat("MM-dd HH:mm", Locale.KOREA).format(new Date(t)); }

  /** 1234 → "1.2k" */
  static String k(long v) { return v < 1000 ? String.valueOf(v) : String.format(Locale.ROOT, "%.1fk", v / 1000.0); }

  /** 한 줄 요약: "5회 · 성공 4 · 실패 1 · 평균 23초 · 토큰 ≈ 보냄 3.2k / 받음 1.1k" */
  static String line(JSONObject o) {
    long n = o.optLong("n"), ok = o.optLong("ok"), late = o.optLong("late"), fail = o.optLong("fail");
    if (n == 0 && o.optLong("in") == 0) return "사용 없음";
    StringBuilder b = new StringBuilder().append(n).append("회 · 성공 ").append(ok);
    if (late > 0) b.append(" · 지연 ").append(late);
    if (fail > 0) b.append(" · 실패 ").append(fail);
    if (ok > 0) b.append(" · 평균 ").append(Math.round(o.optLong("ms") / 1000.0 / ok)).append("초");
    b.append(" · 토큰≈ 보냄 ").append(k(o.optLong("out"))).append(" / 받음 ").append(k(o.optLong("in")));
    return b.toString();
  }

  /** 상태 꼬리표: 한도 의심(24시간 안) > 최근 오류(6시간 안) > 점검 결과 */
  String flag(String id) {
    JSONObject s = of(id);
    long now = System.currentTimeMillis();
    if (now - s.optLong("limitAt") < 24 * 3600_000L) return "⚠️ 한도 도달 의심 " + hhmm(s.optLong("limitAt"));
    if (now - s.optLong("errAt") < 6 * 3600_000L) return "최근 오류: " + s.optString("err") + " " + hhmm(s.optLong("errAt"));
    String h = s.optString("health");
    return h.isEmpty() ? "" : "점검: " + h + " " + hhmm(s.optLong("healthAt"));
  }

  String report(java.util.List<Router.Agent> agents) {
    StringBuilder b = new StringBuilder("📊 사용량 — 오늘 ").append(today()).append("\n(토큰은 오간 글자 수로 어림한 값이에요. 앱이 실제 사용량을 알려 주지 않아요.)\n");
    long[] sum = new long[KEYS.length];
    for (Router.Agent a : agents) {
      JSONObject s = of(a.id), t = s.optJSONObject("today");
      for (int i = 0; i < KEYS.length; i++) sum[i] += t.optLong(KEYS[i]);
      b.append('\n').append(a.enabled ? "• " : "◦ ").append(a.name).append(" — ").append(line(t));
      String f = flag(a.id);
      if (!f.isEmpty()) b.append("\n   ").append(f);
    }
    JSONObject tot = new JSONObject();
    try { for (int i = 0; i < KEYS.length; i++) tot.put(KEYS[i], sum[i]); } catch (Exception ignored) {}
    b.append("\n\n합계 — ").append(line(tot));
    b.append("\n누적은 D-Cast 화면에서 볼 수 있어요. /stats reset 으로 비우기");
    return b.toString();
  }
}
