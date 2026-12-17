package com.dmerge.dcast;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** 설정: 기본값 + adb로 넣은 JSON(토큰, 주인 ID 등)을 덮어쓴다. */
final class Config {
  // 비서별 기본 역할 (2026-12 기준, 앱 설정 화면이나 설정 JSON으로 바꿀 수 있음)
  static final String[][] DEFAULT_AGENTS = {
      // id, 이름, 화면 패키지, 역할, 별칭(쉼표), 실행 패키지(화면과 다를 때만)
      {"duet", "Claude Duet", "com.anthropic.aibo", "리더·오케스트레이션: 일을 나눠 맡기고 결과 정리, 개발·문서·기획·분석", "듀엣,duet,클로드,claude", ""},
      {"chatgpt", "ChatGPT", "com.openai.chatgpt", "글쓰기·카피·아이디어 발상, 두 번째 의견", "챗지피티,chatgpt,gpt,지피티", ""},
      // Gemini 앱(bard)은 실행만 하고 실제 화면은 구글 앱 안에서 뜬다
      {"gemini", "Gemini", "com.google.android.googlequicksearchbox", "구글 서비스(지도·유튜브·메일) 연계, 긴 자료 요약·정리", "제미나이,gemini,재미나이", "com.google.android.apps.bard"},
      {"perplexity", "Perplexity", "ai.perplexity.app.android", "출처 있는 웹 검색·사실 확인·시장 조사", "퍼플렉시티,perplexity,퍼플", ""},
      {"grok", "Grok", "ai.x.grok", "실시간 이슈·뉴스·X 트렌드, 빠른 아이디어", "그록,grok", ""},
      {"muse", "Muse", "com.facebook.aura", "쇼핑·여행·생활 계획, 국내 제휴 서비스 비교(11번가·무신사·요기요·마이리얼트립·쏘카 등)", "뮤즈,muse", ""},
      {"pickle", "Pickle", "com.pickle.client", "실행 담당: 전화·웹 브라우징·가입·예약·주문", "피클,pickle", ""},
  };

  /** 앱별 기본 조정값. 설정 JSON의 agents.<id>.<키>가 있으면 그쪽이 우선.
   *  ignore: 답에서 뺄 화면 문구(정규식), off: 켜져 있으면 끌 버튼의 리소스 ID(쉼표),
   *  skip: 통째로 읽지 않을 화면 구역의 리소스 ID(쉼표, 추천 질문 목록 등) */
  static final String[][] DEFAULT_TUNING = {
      {"duet", "channel", "d-cast"}, // Duet 앱에 이 이름의 채널을 만들어 둔다. 빈 값이면 채널 확인을 건너뛴다
      // Pickle 화면 위 머리줄(친구 초대·프로필 이름)과 읽음 표시. 답이 늦게 오면 이 글자만 답으로 잡혔다
      {"pickle", "ignore", "^(초대|친구 초대|(방금|\\d+분 전|\\d+시간 전)? ?읽음|안 읽음|전송 중|전송됨|입력 중.*)$"},
      // Grok 검색 과정 표시(단계 제목·X 검색·검색어). shortcut: 영문 짧은 줄은 단계 제목으로 보고 뺀다 → 영문 한 단어 답("Yes")도 빠짐, 문제 되면 제거
      {"grok", "ignore", "^(𝕏 ?검색 ?중|X ?검색 ?중|웹 ?검색 ?중|Searching |Searched |Thinking|생각 중)|within_time:|min_faves:|filter:replies|^[A-Za-z][A-Za-z0-9 '’-]{0,30}$"},
      {"duet", "ignore", "^(Claude가 다음 제목의 세션에 메시지를 보냈습니다|시작 위치: |세션 열기$)"},
      {"duet", "rule", "PC 작업: 코드·파일·개발 작업은 내 컴퓨터에 연결된 기존 Claude Code 세션에 맡겨. 새 세션은 꼭 필요할 때만 열어. 끝나면 결과를 3줄 이내로 요약해서 알려 줘."},
      {"gemini", "ignore", "^(Gemini는 Google에서 제공하는|Gemini로 할 수 있는 작업|무엇에 집중해 볼까요|Gemini 자동 모드$|채팅$|태스크$|(오전|오후) \\d{1,2}시$|-?\\d{1,3}°$|°[CF]$|\\|$|\\d{1,3}%$|(온도|강수량|바람|비|눈|흐림|맑음|웨더뉴스)$|높음: |.{1,4}요일 • )"},
      // Computer 모드는 유료 미리보기 → 일반 검색 모드로
      {"perplexity", "off", "computer-mode-toggle"},
      {"perplexity", "skip", "thread-related-section,thread-sources-action,thread-input-upsell,places-thread-map-preview"},
      {"perplexity", "ignore", "(무료 미리보기가 만료|업그레이드하세요|Computer에서 별도의 작업으로|Computer는 더 많은 도구)|^작업 실행$|^(업그레이드|더 읽기|출처 \\d+개|[a-z0-9-]+(\\.[a-z0-9-]+)+( ?\\+ ?\\d+)?|[a-z][a-z0-9-]*( ?\\+ ?\\d+)?)$"},
  };

  String tune(String id, String key) {
    JSONObject o = agentCfg(id);
    if (o.has(key)) return o.optString(key);
    for (String[] t : DEFAULT_TUNING) if (t[0].equals(id) && t[1].equals(key)) return t[2];
    return "";
  }

  int tuneInt(String id, String key, int def) {
    try { String v = tune(id, key); return v.isEmpty() ? def : Integer.parseInt(v.trim()); } catch (NumberFormatException e) { return def; }
  }

  static boolean isDefault(String id) {
    for (String[] d : DEFAULT_AGENTS) if (d[0].equals(id)) return true;
    return false;
  }

  private final SharedPreferences sp;
  JSONObject json;

  Config(Context c) {
    sp = c.getSharedPreferences("relay", Context.MODE_PRIVATE);
    try { json = new JSONObject(sp.getString("cfg", "{}")); } catch (JSONException e) { json = new JSONObject(); }
  }

  synchronized void merge(JSONObject in) throws JSONException {
    for (java.util.Iterator<String> it = in.keys(); it.hasNext(); ) {
      String k = it.next();
      if (k.equals("agents") && json.has("agents")) {
        JSONObject cur = json.getJSONObject("agents"), add = in.getJSONObject("agents");
        for (java.util.Iterator<String> j = add.keys(); j.hasNext(); ) {
          String id = j.next();
          JSONObject a = cur.optJSONObject(id) == null ? new JSONObject() : cur.getJSONObject(id);
          JSONObject b = add.getJSONObject(id);
          for (java.util.Iterator<String> x = b.keys(); x.hasNext(); ) { String kk = x.next(); a.put(kk, b.get(kk)); }
          cur.put(id, a);
        }
      } else {
        json.put(k, in.get(k));
      }
    }
    save();
  }

  synchronized void put(String k, Object v) { try { json.put(k, v); } catch (JSONException ignored) {} save(); }

  private void save() { sp.edit().putString("cfg", json.toString()).apply(); }

  String hubToken() { return json.optString("hubToken", ""); }
  long chatId() { return json.optLong("chatId", 0); }
  String lead() { return json.optString("lead", "duet"); }
  int maxHops() { return json.optInt("maxHops", 4); }
  int timeoutSec() { return json.optInt("timeoutSec", 150); }
  int stableSec() { return json.optInt("stableSec", 6); }

  boolean isOwner(long id) {
    JSONArray a = json.optJSONArray("ownerIds");
    if (a == null) return false;
    for (int i = 0; i < a.length(); i++) if (a.optLong(i) == id) return true;
    return false;
  }

  boolean hasOwner() { JSONArray a = json.optJSONArray("ownerIds"); return a != null && a.length() > 0; }

  JSONObject agentCfg(String id) {
    JSONObject a = json.optJSONObject("agents");
    JSONObject o = a == null ? null : a.optJSONObject(id);
    return o == null ? new JSONObject() : o;
  }

  synchronized void setAgent(String id, String key, Object v) {
    try {
      JSONObject a = json.optJSONObject("agents");
      if (a == null) { a = new JSONObject(); json.put("agents", a); }
      JSONObject o = a.optJSONObject(id);
      if (o == null) { o = new JSONObject(); a.put(id, o); }
      o.put(key, v);
    } catch (JSONException ignored) {}
    save();
  }

  /** 기본 비서 + 설정 화면에서 직접 연결한 앱(custom 목록) */
  List<Router.Agent> agents() {
    List<Router.Agent> out = new ArrayList<>();
    for (String[] d : DEFAULT_AGENTS) out.add(build(d[0], d[1], d[2], d[3], d[4], d[5]));
    JSONArray cs = json.optJSONArray("custom");
    if (cs != null) for (int i = 0; i < cs.length(); i++) {
      String id = cs.optString(i);
      JSONObject o = agentCfg(id);
      if (o.optString("pkg").isEmpty()) continue;
      out.add(build(id, id, "", "", id, ""));
    }
    return out;
  }

  private Router.Agent build(String id, String name, String pkg, String role, String aliases, String launch) {
    JSONObject o = agentCfg(id);
    List<String> al = new ArrayList<>();
    for (String s : o.optString("aliases", aliases).split(",")) if (!s.trim().isEmpty()) al.add(s.trim());
    String nm = o.optString("name", name);
    if (!al.contains(nm.replace(" ", ""))) al.add(nm.replace(" ", ""));
    Router.Agent a = new Router.Agent(id, nm, o.optString("pkg", pkg), o.optString("role", role), al);
    a.launch = o.optString("launch", launch.isEmpty() ? a.pkg : launch);
    a.rule = tune(id, "rule");
    a.enabled = o.optBoolean("enabled", true);
    return a;
  }

  /** 설치된 앱을 비서로 연결. id는 앱 이름에서 만들되 겹치면 숫자를 붙인다. */
  synchronized String addCustom(String name, String pkg) {
    String base = name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9가-힣]", "");
    if (base.isEmpty()) base = "app";
    String id = base;
    for (int n = 2; isDefault(id) || json.optJSONObject("agents") != null && json.optJSONObject("agents").has(id); n++) id = base + n;
    try {
      JSONArray cs = json.optJSONArray("custom");
      if (cs == null) { cs = new JSONArray(); json.put("custom", cs); }
      cs.put(id);
      JSONObject a = json.optJSONObject("agents");
      if (a == null) { a = new JSONObject(); json.put("agents", a); }
      a.put(id, new JSONObject().put("name", name).put("pkg", pkg).put("role", "직접 연결한 앱").put("aliases", base));
    } catch (JSONException ignored) {}
    save();
    return id;
  }

  synchronized void removeCustom(String id) {
    JSONArray cs = json.optJSONArray("custom"), keep = new JSONArray();
    if (cs != null) for (int i = 0; i < cs.length(); i++) if (!id.equals(cs.optString(i))) keep.put(cs.optString(i));
    try { json.put("custom", keep); JSONObject a = json.optJSONObject("agents"); if (a != null) a.remove(id); } catch (JSONException ignored) {}
    save();
  }

  /** 설정 화면에서 기본값으로 되돌리기(이름·역할·별칭) */
  synchronized void resetAgent(String id) {
    JSONObject o = json.optJSONObject("agents") == null ? null : json.optJSONObject("agents").optJSONObject(id);
    if (o == null) return;
    o.remove("name"); o.remove("role"); o.remove("aliases");
    save();
  }
}
