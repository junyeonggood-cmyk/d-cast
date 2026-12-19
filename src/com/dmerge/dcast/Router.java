package com.dmerge.dcast;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 누가 답할지 정하고, 비서에게 보낼 문장을 만든다. 안드로이드 의존 없음(JVM 테스트용). */
public final class Router {

  public static final class Agent {
    public final String id, name, pkg, role;
    public final List<String> aliases;
    public boolean enabled = true;
    /** 실행할 앱 패키지. 보통 pkg와 같고, Gemini처럼 다른 앱 화면에서 뜨면 다르다. */
    public String launch;
    /** 이 비서에게만 붙는 추가 규칙(예: Duet의 PC 세션 사용법) */
    public String rule = "";

    public Agent(String id, String name, String pkg, String role, List<String> aliases) {
      this.id = id; this.name = name; this.pkg = pkg; this.role = role; this.aliases = aliases; this.launch = pkg;
    }
  }

  /** 비서에게 넘길 일 하나 */
  public static final class Handoff {
    public final Agent to;
    public final String text;
    Handoff(Agent to, String text) { this.to = to; this.text = text; }
  }

  private static final Pattern MENTION = Pattern.compile("@([\\p{L}\\p{N}_]+)");
  private static final Set<String> ALL = new LinkedHashSet<>(java.util.Arrays.asList("all", "모두", "다들", "전원"));

  private final List<Agent> agents;
  private final String leadId;

  public Router(List<Agent> agents, String leadId) {
    this.agents = agents;
    this.leadId = leadId;
  }

  public Agent find(String alias) {
    String a = alias.toLowerCase(Locale.ROOT);
    for (Agent ag : agents) {
      if (ag.id.equalsIgnoreCase(a) || ag.name.equalsIgnoreCase(a)) return ag;
      for (String s : ag.aliases) if (s.equalsIgnoreCase(a)) return ag;
    }
    return null;
  }

  /** 사용자 메시지: 이름이 불린 비서들, @모두면 전원, 아무도 안 불렸으면 리더. */
  public List<Agent> targetsForUser(String text) {
    Set<Agent> out = new LinkedHashSet<>();
    Matcher m = MENTION.matcher(text);
    while (m.find()) {
      String a = m.group(1);
      if (ALL.contains(a.toLowerCase(Locale.ROOT))) {
        for (Agent ag : agents) if (ag.enabled) out.add(ag);
      } else {
        Agent ag = find(a);
        if (ag != null && ag.enabled) out.add(ag);
      }
    }
    if (out.isEmpty()) {
      Agent lead = find(leadId);
      if (lead != null && lead.enabled) out.add(lead);
    }
    return new ArrayList<>(out);
  }

  /** 비서 답변에서 '줄 맨 앞 @이름' 으로 시작하는 부분을 다른 비서에게 넘길 일로 뽑는다. */
  public List<Handoff> handoffs(Agent from, String reply) {
    List<Handoff> out = new ArrayList<>();
    Agent cur = null;
    StringBuilder buf = new StringBuilder();
    for (String raw : reply.split("\n")) {
      String line = raw.trim();
      Matcher m = Pattern.compile("^@([\\p{L}\\p{N}_]+)[\\s:,]*(.*)$").matcher(line);
      Agent to = m.matches() ? find(m.group(1)) : null;
      if (to != null) {
        flush(out, cur, buf, from);
        cur = to;
        buf.setLength(0);
        buf.append(m.group(2));
      } else if (cur != null) {
        if (line.isEmpty()) { flush(out, cur, buf, from); cur = null; buf.setLength(0); }
        else buf.append('\n').append(line);
      }
    }
    flush(out, cur, buf, from);
    return out;
  }

  private static void flush(List<Handoff> out, Agent to, StringBuilder buf, Agent from) {
    if (to == null || (from != null && to.id.equals(from.id)) || !to.enabled) return; // 자기 자신에게 넘기기 금지
    String t = buf.toString().trim();
    if (!t.isEmpty()) out.add(new Handoff(to, t));
  }

  /** '끝나면 알려 드릴게요'처럼 결과를 나중에 주겠다는 답 → 끝난 것으로 보지 않고 계속 거둔다 */
  private static final Pattern PROMISE = Pattern.compile("(?i)((끝나|완료되|마치|마무리되|나오)면[^\\n]{0,12}(알려|공유|보고|전달|올려)|세션에 메시지를 보냈|세션을 시작|결과가 오면|will (let you know|report back)|once (it's )?done)");

  public static boolean promisesFollowUp(String reply) { return reply != null && PROMISE.matcher(reply).find(); }

  /** 텔레그램 /stop(봇 이름이 붙은 /stop@봇 포함, /abort·/중단·/정지)인지 */
  public static boolean isStopCommand(String text) {
    if (text == null) return false;
    String t = text.trim();
    if (!t.startsWith("/")) return false;
    t = t.substring(1);
    int sp = t.indexOf(' ');
    if (sp >= 0) t = t.substring(0, sp);
    int at = t.indexOf('@');
    if (at >= 0) t = t.substring(0, at);
    String c = t.toLowerCase(Locale.ROOT);
    return c.equals("stop") || c.equals("abort") || c.equals("중단") || c.equals("정지");
  }

  /** 작업이 끝난 뒤 휴대폰을 홈 화면으로 돌려야 하는지:
   *  남은 작업이 없고, 응답 없음·오류로 끝났거나 정리(묶음)까지 끝났을 때. */
  public static boolean shouldReturnHome(boolean idle, boolean failedOrEmpty, boolean synth, boolean roundFinished) {
    return idle && (failedOrEmpty || synth || roundFinished);
  }

  private static final Pattern SUMMARY_REQ = Pattern.compile("(정리|요약|종합|취합|모아|구조화|한눈에|결론 ?내)");

  /** 사용자가 정리·요약을 부탁했는지 → 최근 대화를 길게(전문) 붙인다 */
  public static boolean isSummaryRequest(String text) { return text != null && SUMMARY_REQ.matcher(text).find(); }

  private static final Pattern SUMMARY_HEAD = Pattern.compile("^[\\s*#>\\-\\[【]{0,4}(요약|핵심 ?요약|TL;?DR)[\\]】*\\s]{0,4}([:：]\\s*(.*))?$", Pattern.CASE_INSENSITIVE);
  private static final Pattern FULL_HEAD = Pattern.compile("^[\\s*#>\\-\\[【]{0,4}(전문|전체 ?내용|상세|자세한 내용|본문)[\\]】*\\s]{0,4}[:：]?\\s*$");

  /**
   * 단톡방에 올릴 짧은 판. 답 맨 앞의 '요약:' 블록이 있으면 그것만, 없으면 짧은 답은 그대로,
   * 긴 답은 앞부분을 문단 경계에서 자른다. 전문은 D-Cast가 갖고 다른 비서에게만 넘긴다.
   */
  public static String brief(String reply, int max) {
    String r = reply == null ? "" : reply.trim();
    String[] lines = r.split("\n");
    for (int i = 0; i < lines.length && i < 10; i++) {
      java.util.regex.Matcher m = SUMMARY_HEAD.matcher(lines[i].trim());
      if (!m.matches()) continue;
      StringBuilder b = new StringBuilder();
      if (m.group(3) != null && !m.group(3).trim().isEmpty()) b.append(m.group(3).trim());
      int j = i + 1;
      for (; j < lines.length; j++) {
        String l = lines[j].trim();
        if (l.isEmpty() || FULL_HEAD.matcher(l).matches()) break;
        if (b.length() > 0) b.append('\n');
        b.append(l);
      }
      String body = b.toString();
      // 요약은 앞에 [요약]을 붙인다. 첫 줄이 목록이면 줄을 바꿔서
      String s = (body.startsWith("-") || body.startsWith("•") || body.matches("(?s)^\\d+[.)].*") ? "[요약]\n" : "[요약] ") + clip(body, max);
      int rest = 0;
      for (int k = j; k < lines.length; k++) rest += lines[k].trim().length();
      return rest > 0 ? s + "\n(전문 " + r.length() + "자는 비서들끼리 전달)" : s;
    }
    if (r.length() <= max) return r;
    return clip(r, max) + "\n(전문 " + r.length() + "자 · /full 로 보기)";
  }

  /** 줄여 올린 글이면 끝의 안내를 "더보기 /full_id"로 바꾼다. 텔레그램은 /명령을 눌러 보낼 수 있는 링크로 보여 준다 */
  public static String more(String shown, String reply, String id) {
    if (shown.equals(reply == null ? "" : reply.trim())) return shown;
    return shown.replaceFirst("\n\\(전문 [^\n]*\\)$", "") + "\n▶ 더보기 /full_" + id;
  }

  /** max자 안에서 문단(줄) 경계로 자른다 */
  static String clip(String s, int max) {
    if (s.length() <= max) return s;
    int cut = s.lastIndexOf('\n', max);
    if (cut < max / 2) cut = max;
    return s.substring(0, cut).trim() + " …";
  }

  /**
   * 정리 담당에게 보낼 글: 원래 요청 + 각 비서 결과 전문 → 사용자가 바로 판단할 수 있는 구조로.
   * results: {이름, 답} 순서대로. 넘기기는 금지(정리만).
   */
  public String synthPrompt(Agent to, String request, List<String[]> results, int maxChars) {
    StringBuilder p = new StringBuilder();
    p.append("[AI 비서 단톡방 · 정리 요청] 너는 ").append(to.name).append(" — 리더(정리 담당)\n");
    p.append("아래는 사용자 요청과, 멤버들이 나눠 맡아 낸 결과 전문이야. 사용자가 텔레그램에서 바로 이해하고 결정할 수 있게 구조화해 정리해. 다른 멤버에게 일을 넘기지 마('@이름' 줄 금지).\n");
    p.append("형식(전체 700자 이내):\n결론: 1~2줄\n멤버별 핵심:\n- 이름: 한 줄\n결정 필요: 번호 목록(없으면 '없음')\n다음 단계: 1~2줄\n");
    p.append("\n[사용자 요청]\n").append(request).append("\n\n[멤버 결과]\n");
    int budget = Math.max(1000, maxChars - p.length());
    int each = results.isEmpty() ? budget : budget / results.size();
    for (String[] r : results) {
      String body = r[1] == null || r[1].isEmpty() ? "(답 없음)" : r[1];
      if (body.length() > each) body = body.substring(0, each) + "…(줄임)";
      p.append("■ ").append(r[0]).append("\n").append(body).append("\n\n");
    }
    return p.toString().trim();
  }

  /** 토큰 어림: 한글·한자 등은 글자당 약 0.8토큰, 영문·숫자·기호는 4글자당 1토큰. 공백은 뺀다. */
  public static long tokens(String s) {
    if (s == null) return 0;
    double t = 0;
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (Character.isWhitespace(c)) continue;
      t += c < 0x3000 ? 0.25 : 0.8;
    }
    return Math.round(Math.ceil(t));
  }

  private static final Pattern LIMIT = Pattern.compile(
      "(?i)(한도에 도달|사용 ?한도|한도를 초과|한도가 초과|무료 .{0,12}(모두|다) 사용|limit reached|reached (your|the) [a-z ]{0,20}limit|usage limit|rate limit|out of (free )?messages|"
          + "upgrade to (plus|pro|premium|supergrok)|플랜을 업그레이드하면 계속|나중에 다시 시도|try again (later|in \\d))");

  /** 비서 답이 '사용 한도에 걸렸다'는 안내로 보이는지. 긴 일반 답에 단어가 섞인 경우는 빼려고 짧은 답만 본다. */
  public static boolean hitLimit(String reply) {
    return reply != null && reply.length() < 400 && LIMIT.matcher(reply).find();
  }

  /** 비서 앱 입력창에 넣을 문장. 매번 짧은 역할 머리말을 붙여 앱 대화가 새로 시작돼도 규칙을 안다. */
  public String prompt(Agent to, String fromName, String request, List<String> recent, int maxContext) {
    return prompt(to, fromName, request, recent, maxContext, 400);
  }

  /** perLine: 최근 대화 한 줄(한 사람의 말)을 몇 자까지 넣을지. 정리 요청이면 길게. */
  public String prompt(Agent to, String fromName, String request, List<String> recent, int maxContext, int perLine) {
    StringBuilder roster = new StringBuilder();
    for (Agent a : agents) {
      if (!a.enabled || a == to) continue;
      if (roster.length() > 0) roster.append(", ");
      roster.append('@').append(a.aliases.isEmpty() ? a.id : a.aliases.get(0)).append('(').append(a.role).append(')');
    }
    StringBuilder ctx = new StringBuilder();
    for (int i = recent.size() - 1; i >= 0; i--) {
      String l = recent.get(i);
      if (perLine <= 400) l = l.replace('\n', ' ');
      if (l.length() > perLine) l = l.substring(0, perLine) + "…";
      if (ctx.length() + l.length() + 1 > maxContext) break;
      ctx.insert(0, l + "\n");
    }
    StringBuilder p = new StringBuilder();
    p.append("[AI 비서 단톡방] 너는 ").append(to.name).append(" — 담당: ").append(to.role).append('\n');
    p.append("다른 멤버: ").append(roster).append('\n');
    p.append("규칙: 다른 멤버에게 일을 넘길 땐 줄 맨 앞에 '@이름 할 일'을 써. 전화·웹 가입·예약·주문처럼 앱 밖에서 실제로 하는 일은 @피클에게 넘겨. ");
    p.append("단톡방(사용자)에는 요약만 올라가고 전체 내용은 다른 멤버에게 전달돼. 답이 5줄을 넘으면 맨 앞에 '요약:'으로 시작해 3줄 이내로 결론과 사용자가 결정할 것을 먼저 쓰고, 빈 줄 다음에 전체 내용을 써.\n");
    if (to.rule != null && !to.rule.isEmpty()) p.append(to.rule).append('\n');
    if (ctx.length() > 0) p.append("\n[최근 대화]\n").append(ctx);
    p.append("\n[").append(fromName).append("의 요청]\n").append(request);
    return p.toString();
  }

  /** 다시 거둔 글에서 이미 올린 글(prev)에 있던 줄을 빼고 새로 붙은 줄만. 없으면 "" */
  public static String newPart(String prev, String now) {
    if (prev == null || prev.isEmpty()) return now;
    if (ReplyCollector.norm(prev).equals(ReplyCollector.norm(now))) return "";
    java.util.Set<String> old = new java.util.HashSet<>();
    for (String l : prev.split("\n")) old.add(ReplyCollector.norm(l));
    StringBuilder b = new StringBuilder();
    for (String l : now.split("\n")) {
      String n = ReplyCollector.norm(l);
      if (n.isEmpty() || old.contains(n)) continue;
      if (b.length() > 0) b.append("\n");
      b.append(l);
    }
    return b.toString().trim();
  }
}
