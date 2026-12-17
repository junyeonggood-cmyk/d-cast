package com.dmerge.dcast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 화면에 보이는 글자들을 여러 번 훑어서 '보낸 뒤 새로 생긴 답'만 모은다.
 * 스트리밍으로 같은 문단이 길어지면("안녕" → "안녕하세요") 앞의 것을 갈아 끼운다.
 * 화면 밖으로 밀려 올라간 문단도 이미 모은 것은 남는다. 안드로이드 의존 없음(JVM 테스트용).
 */
public final class ReplyCollector {
  /** 앱 하단에 늘 붙어 있는 안내문 */
  static final Pattern FOOTER = Pattern.compile("(실수할 수 있|실수를 할 수 있|can make mistakes|check important info|중요한 정보는 확인|도움이 되었나요|즐겁게 사용하고 계신가요|enjoying (grok|chatgpt|gemini|the app)|사업자 ?등록 ?번호|was this (response |conversation )?helpful)", Pattern.CASE_INSENSITIVE);
  /** 답이 아닌 진행 표시(생각 중… 등). 앱별 무시 규칙은 extraIgnore로 더한다. */
  static final Pattern STATUS = Pattern.compile(
      "(?i)^((웹 ?|사이트 ?|자료 ?|웹사이트 \\d+개 ?)?(생각 ?중|생각하는 ?중|검색 ?중|검색하는 ?중|작업 ?중|답변 ?(생성|작성) ?중|입력 ?중|전송 ?중)|\\d+ ?(s|초|분)\\s?동안 생각함|생각함|thought for \\d+ ?s(econds)?|thinking|searching( the web)?|working|typing|reasoning|sending)[.…]*$");

  /** Driver가 넣는 '답 아래 버튼 줄' 표시. 새 답을 받은 뒤 이 표시가 나오면 그 아래(추천 질문 등)는 답이 아니다 */
  public static final String ACTIONS = "\u2063actions";

  /** 말풍선 펼치기 같은 화면 버튼 글자 */
  static final Pattern UI = Pattern.compile("(?i)^(더 ?보기|더 ?읽기|접기|생각 ?노트|생각 ?과정|사고 ?과정|thinking notes|show thinking|show more|see more|read more|show less)$");

  private final Map<String, Integer> baseline = new HashMap<>();
  private final String sent;
  private final Pattern extraIgnore;
  private final List<String> parts = new ArrayList<>();

  public ReplyCollector(List<String> before, String sent, Pattern extraIgnore) {
    for (String b : before) if (b != null) baseline.merge(b.trim(), 1, Integer::sum);
    this.sent = norm(sent);
    this.extraIgnore = extraIgnore;
  }

  /** 한 번 훑은 결과(화면 위→아래 순서)를 반영한다. */
  public void add(List<String> screen) {
    // 내가 보낸 말풍선이 보이면 그 아래만 본다. 말풍선이 안 보이면 보내기 전 화면에 있던 글을 뺀다.
    int anchor = -1;
    if (!sent.isEmpty()) for (int i = 0; i < screen.size(); i++) if (screen.get(i) != null && isSentBubbleEdge(screen.get(i).trim())) anchor = i;
    boolean took = false, inBubble = anchor >= 0;
    for (int i = 0; i < screen.size(); i++) {
      String s = screen.get(i);
      if (s == null) continue;
      if (s.equals(ACTIONS)) { if (took && i > anchor) break; continue; }
      String t = s.trim();
      Integer base = baseline.get(t);
      // 보낸 말풍선 아래는 전부 새 답(예전 답과 똑같아도). 옛 답이 위로 밀려나면 개수 비교가 틀리기 때문
      boolean old = base != null && anchor < 0;
      if (t.isEmpty() || i < anchor || old) continue;
      // 긴 질문은 말풍선이 여러 줄 노드로 나뉜다 → 기준점 바로 뒤에 이어지는 보낸 글 조각은 건너뛴다(답 시작 전까지만)
      if (inBubble && i > anchor) { if (isSentEcho(t) || UI.matcher(t).matches()) continue; inBubble = false; }
      if ((anchor < 0 ? isSentEcho(t) : (i == anchor || norm(t).equals(sent))) || STATUS.matcher(t).matches() || UI.matcher(t).matches() || FOOTER.matcher(t).find()) continue;
      if (extraIgnore != null && extraIgnore.matcher(t).find()) continue;
      merge(t);
      took = true;
    }
  }

  private boolean isSentEcho(String t) {
    String n = norm(t);
    // 내가 보낸 말풍선(잘려 보일 수 있음)
    return n.length() >= 8 ? sent.contains(n) : sent.equals(n);
  }

  /** 보낸 말풍선의 처음이나 끝 조각(답 속 문장이 보낸 글 '중간'에 우연히 들어 있어도 기준점으로 삼지 않게) */
  private boolean isSentBubbleEdge(String t) {
    String n = norm(t);
    if (n.length() < 8) return sent.equals(n);
    if (sent.startsWith(n) || sent.endsWith(n)) return true;
    // 긴 말풍선은 앱이 글자를 조금 바꿔 보여 줄 수 있다(예: Duet 정리 요청) → 앞 60자가 같고 길이가 비슷하면 보낸 말풍선
    return n.length() >= 60 && sent.startsWith(n.substring(0, 60)) && Math.abs(n.length() - sent.length()) < sent.length() / 5 + 20;
  }

  private void merge(String t) {
    String nt = norm(t);
    for (int i = 0; i < parts.size(); i++) {
      String p = norm(parts.get(i));
      if (p.equals(nt) || p.startsWith(nt)) return;      // 이미 있거나 더 긴 판을 가짐(공백 차이 무시)
      if (nt.startsWith(p)) { parts.set(i, t); dropPrefixesOf(t, i); return; } // 스트리밍으로 길어짐
    }
    parts.add(t);
  }

  /** 같은 문단의 덜 자란 판이 둘 이상 들어온 경우 정리 */
  private void dropPrefixesOf(String t, int keep) {
    for (int j = parts.size() - 1; j >= 0; j--) if (j != keep && norm(t).startsWith(norm(parts.get(j)))) { parts.remove(j); if (j < keep) keep--; }
  }

  public String text() {
    // 목록 기호(•, 1, 2.)만 따로 읽힌 줄은 다음 줄 앞에 붙인다. 개체 자리표(￼)는 뺀다
    StringBuilder b = new StringBuilder();
    String mark = null;
    for (String p : parts) {
      String s = p.replace("\uFFFC", "").trim();
      if (s.isEmpty()) continue;
      if (BULLET.matcher(s).matches()) { mark = s.matches("\\d+") ? s + "." : s; continue; }
      if (b.length() > 0) b.append('\n');
      if (mark != null) { b.append(mark).append(' '); mark = null; }
      b.append(s);
    }
    return b.toString();
  }

  private static final Pattern BULLET = Pattern.compile("^([•·\\-*▪◦]|\\d{1,2}[.)]?)$");

  public boolean isEmpty() { return parts.isEmpty(); }

  /** 화면에 지금 남아 있는 것만 남긴다(사라진 진행 표시 정리용). 밀려 올라간 문단은 첫 줄~마지막 보이는 줄 사이라 유지. */
  public void dropVanished(List<String> screen) {
    Set<String> now = new HashSet<>();
    for (String s : screen) if (s != null) now.add(s.trim());
    // 보낸 말풍선이 아직 보이면 위로 밀려난 답은 없다 → 안 보이는 것은 모두 잠깐 떴던 표시(예: Grok 단계 제목)
    boolean anchorVisible = false;
    for (String s : screen) if (s != null && !sent.isEmpty() && isSentBubbleEdge(s.trim())) anchorVisible = true;
    if (anchorVisible) { parts.removeIf(p -> !now.contains(p)); return; }
    int lastVisible = -1;
    for (int i = 0; i < parts.size(); i++) if (now.contains(parts.get(i))) lastVisible = i;
    // 마지막으로 보이는 문단 뒤에 붙었다가 사라진 것 = 일시적 표시
    while (parts.size() > lastVisible + 1 && lastVisible >= 0) parts.remove(parts.size() - 1);
  }

  public static String norm(String s) { return s.replaceAll("[\\u200B-\\u200F\\u2060-\\u2069\\uFEFF]", "").replaceAll("[\\s\\u00A0\\u202F]+", " ").trim(); }
}
