package com.dmerge.dcast;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** 휴대폰 화면을 직접 조작하는 손. 비서 앱 열기·입력·전송·화면 글자 읽기만 한다. */
public class Driver extends AccessibilityService {
  static final String TAG = "Relay";
  static volatile Driver I;

  static final Pattern SEND = Pattern.compile("(?i)(보내기|전송|send|submit|제출)");
  static final Pattern STOP = Pattern.compile("(?i)(^stop|중지|정지|멈추기|생성 ?중단|stop generating|stop response)");

  @Override protected void onServiceConnected() {
    I = this;
    Log.i(TAG, "driver connected");
    RelayService.start(this);
  }

  @Override public boolean onUnbind(Intent intent) { I = null; return super.onUnbind(intent); }
  @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
  @Override public void onInterrupt() {}

  // ---------- 화면 찾기 ----------

  /** pkg 앱의 창 루트. 없으면 null. */
  AccessibilityNodeInfo root(String pkg) {
    // 캐시된 글자는 스트리밍 마지막 몇 글자가 늦게 반영된다 → 매번 새로 읽기 (1초에 한 번 정도라 부담 적음)
    if (android.os.Build.VERSION.SDK_INT >= 34) clearCache();
    for (AccessibilityWindowInfo w : getWindows()) {
      if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
      AccessibilityNodeInfo r = w.getRoot();
      if (r != null && pkg.contentEquals(r.getPackageName() == null ? "" : r.getPackageName())) return r;
    }
    AccessibilityNodeInfo r = getRootInActiveWindow();
    return r != null && r.getPackageName() != null && pkg.contentEquals(r.getPackageName()) ? r : null;
  }

  /** pkg 앱의 모든 창(본 화면 + 같은 앱의 작은 창)의 노드. Duet은 작은 안내 창을 따로 띄운다 */
  List<AccessibilityNodeInfo> nodesAll(String pkg) {
    if (android.os.Build.VERSION.SDK_INT >= 34) clearCache();
    List<AccessibilityNodeInfo> out = new ArrayList<>();
    for (AccessibilityWindowInfo w : getWindows()) {
      if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
      AccessibilityNodeInfo r = w.getRoot();
      if (r != null && pkg.contentEquals(r.getPackageName() == null ? "" : r.getPackageName())) walk(r, out);
    }
    // 창 목록에 본 화면이 빠지는 때가 있다 → 활성 창도 더한다(중복은 무해)
    AccessibilityNodeInfo a = getRootInActiveWindow();
    if (a != null && a.getPackageName() != null && pkg.contentEquals(a.getPackageName())) walk(a, out);
    return out;
  }

  String foreground() {
    AccessibilityNodeInfo r = getRootInActiveWindow();
    return r == null || r.getPackageName() == null ? "" : r.getPackageName().toString();
  }

  /** 지금 다루는 비서 앱에서 읽지 않을 구역의 리소스 ID 끝부분(설정 skip). 화면 작업은 한 줄로 돌므로 하나만 둔다. */
  volatile String[] skip = new String[0];

  /** /stop 신호. 앱 열기·채널 이동·입력창 찾기 같은 대기·반복 동작이 바로 빠져나오게 한다. */
  private volatile boolean abort;
  void beginOp() { abort = false; }
  void abortOp() { abort = true; }

  /** skip 구역은 아래 노드까지 통째로 뺀다 */
  private void walkSkip(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out) {
    if (n == null) return;
    String id = n.getViewIdResourceName();
    if (id != null) for (String s : skip) if (!s.isEmpty() && id.endsWith(s)) return;
    out.add(n);
    for (int i = 0; i < n.getChildCount(); i++) walkSkip(n.getChild(i), out);
  }

  static void walk(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out) {
    if (n == null) return;
    out.add(n);
    for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), out);
  }

  static List<AccessibilityNodeInfo> all(AccessibilityNodeInfo root) {
    List<AccessibilityNodeInfo> out = new ArrayList<>();
    walk(root, out);
    return out;
  }

  /** 눈에 안 보이는 글자(방향 표시·단어 연결·폭 없는 공백) */
  static final Pattern INVISIBLE = Pattern.compile("[\u200B-\u200F\u2060-\u2069\uFEFF]");
  /** 말풍선 설명 앞의 '나: ' (화면 읽기용 설명) */
  static final Pattern SPEAKER = Pattern.compile("^(나|You|Me|You said)\\s*:\\s*");

  static String label(AccessibilityNodeInfo n) {
    CharSequence t = n.getText();
    if (t != null && t.length() > 0) return INVISIBLE.matcher(t).replaceAll("");
    CharSequence d = n.getContentDescription();
    return d == null ? "" : SPEAKER.matcher(INVISIBLE.matcher(d).replaceAll("")).replaceFirst("");
  }

  /** 답 아래 버튼 줄(복사·좋아요·공유·다시 생성…). 화면 글자 목록에 표시(ReplyCollector.ACTIONS)로 넣어, 새 답이 거기서 끝났음을 알린다 */
  static final Pattern ACTION_BTN = Pattern.compile("(?i)^(복사|복사하기|좋아요|별로예요|싫어요|공유|공유하기|다시 생성|다시 쓰기|이 응답 다시 생성하기|소리 내어 읽기|copy|share|like|dislike|regenerate|read aloud|good response|bad response)$");

  /** 화면 글자를 위→아래 순서로. 입력창과 짧은 버튼 글자는 뺀다(버튼은 답이 아님). */
  List<String> screenTexts(String pkg) {
    AccessibilityNodeInfo r = root(pkg);
    if (r == null) return Collections.emptyList();
    List<AccessibilityNodeInfo> ns = new ArrayList<>();
    walkSkip(r, ns);
    List<Object[]> items = new ArrayList<>();
    Rect b = new Rect();
    // 화면 아래쪽 입력칸 줄(입력창·'빠른'·'말하기' 같은 버튼 글자)은 답이 아니다 → 입력창 윗선부터 아래는 뺀다
    Rect rb = new Rect();
    r.getBoundsInScreen(rb);
    int cutoff = Integer.MAX_VALUE;
    for (AccessibilityNodeInfo n : ns) {
      if (!n.isVisibleToUser()) continue;
      String s = label(n).trim();
      boolean edit = n.isEditable(), hint = !edit && s.length() <= 40 && HINT.matcher(s).find();
      if (!edit && !hint) continue;
      n.getBoundsInScreen(b);
      // 입력창은 화면 아래 절반, 자리 표시 글자는 아래 20%에 있을 때만(답 속 '메시지' 같은 말로 잘리지 않게)
      if (b.top > rb.top + rb.height() * (edit ? 0.5 : 0.8)) cutoff = Math.min(cutoff, b.top);
    }
    List<Integer> actionTops = new ArrayList<>();
    for (AccessibilityNodeInfo n : ns) {
      if (n.isEditable() || !n.isVisibleToUser()) continue;
      String s = label(n);
      if (s.isEmpty()) continue;
      if ((n.getText() == null || n.getText().length() == 0) && ACTION_BTN.matcher(s.trim()).matches()) {
        n.getBoundsInScreen(b);
        if (b.top < cutoff) actionTops.add(b.top);
        continue;
      }
      boolean textual = n.getText() != null && n.getText().length() > 0;
      if (!textual && s.length() < 30) continue;          // 아이콘 설명(복사, 좋아요…)
      if (n.isClickable() && s.length() < 20 && !textual) continue;
      CharSequence cls = n.getClassName();
      if (s.length() < 20 && (STOP.matcher(s).find() || (cls != null && cls.toString().endsWith("Button")))) continue; // 버튼 글자
      n.getBoundsInScreen(b);
      if (b.top >= cutoff - 4) continue;
      items.add(new Object[]{b.top, b.left, s});
    }
    // 같은 줄(±30px)에 버튼이 2개 이상이면 '답 아래 버튼 줄'(코드 블록의 복사 버튼 하나는 해당 없음)
    Collections.sort(actionTops);
    for (int i = 0, lastMark = -1000; i + 1 < actionTops.size(); i++) {
      int t0 = actionTops.get(i);
      if (actionTops.get(i + 1) - t0 <= 30 && t0 - lastMark > 60) { items.add(new Object[]{t0, 0, ReplyCollector.ACTIONS}); lastMark = t0; }
    }
    Collections.sort(items, (x, y) -> {
      int c = Integer.compare((int) x[0], (int) y[0]);
      return c != 0 ? c : Integer.compare((int) x[1], (int) y[1]);
    });
    List<String> out = new ArrayList<>();
    for (Object[] it : items) out.add((String) it[2]);
    return out;
  }

  /** 입력창: 편집 가능한 것 중 가장 아래(채팅 입력은 보통 하단). */
  AccessibilityNodeInfo input(String pkg) {
    AccessibilityNodeInfo r = root(pkg);
    if (r == null) return null;
    AccessibilityNodeInfo best = null;
    int bestTop = -1;
    Rect b = new Rect();
    for (AccessibilityNodeInfo n : all(r)) {
      if (!n.isEditable() || !n.isVisibleToUser()) continue;
      n.getBoundsInScreen(b);
      if (b.top > bestTop) { bestTop = b.top; best = n; }
    }
    return best;
  }

  static final Pattern HINT = Pattern.compile("(?i)(물어보세요|무엇이든|질문하기|follow-? ?up|메시지 입력|^메시지$|message|ask anything|^ask )");
  /** 앱 평가·만족도 창 — 닫기 버튼이 없어 뒤로 가기로 닫는다 */
  static final Pattern RATE = Pattern.compile("(?i)(즐겁게 사용하고 계신가요|앱을 평가|별점을|enjoying (grok|chatgpt|gemini|the app)|rate (us|this app))");
  static final Pattern DISMISS = Pattern.compile("(?i)^(닫기|시트 닫기|[가-힣]{1,6} ?목록 닫기|메뉴 닫기|나중에|나중에 하기|다음에|건너뛰기|close|not now|skip|dismiss|no thanks|maybe later)$");

  /** 입력창 찾기. 안 보이면 ① 안내·홍보 팝업 닫기 ② 입력 자리('…물어보세요')를 눌러 입력창 열기를 해 본다.
   *  (ChatGPT·Perplexity는 자리를 눌러야 실제 입력창이 생긴다) */
  AccessibilityNodeInfo findInput(String pkg) {
    for (int k = 0; k < 4; k++) {
      if (abort) return null;
      AccessibilityNodeInfo in = input(pkg);
      if (in != null) return in;
      AccessibilityNodeInfo r = root(pkg);
      if (r == null) return null;
      AccessibilityNodeInfo close = null, hint = null;
      boolean rate = false;
      Rect b = new Rect();
      int hintTop = -1;
      for (AccessibilityNodeInfo n : all(r)) {
        if (!n.isVisibleToUser()) continue;
        String s = label(n).trim();
        if (s.isEmpty() || s.length() > 40) continue;
        if (close == null && DISMISS.matcher(s).matches()) close = n;
        if (RATE.matcher(s).find()) rate = true;
        if (HINT.matcher(s).find()) { n.getBoundsInScreen(b); if (b.top > hintTop) { hintTop = b.top; hint = n; } }
      }
      if (rate) { Log.i(TAG, "평가 창 닫기(뒤로)"); performGlobalAction(GLOBAL_ACTION_BACK); }
      else if (close != null) {
        Log.i(TAG, "팝업 닫기: " + label(close));
        // 바깥 영역('시트 닫기')은 눌러도 안 닫히는 앱이 있다 → 두 번째부터는 뒤로 가기
        if (k == 0) click(close); else performGlobalAction(GLOBAL_ACTION_BACK);
      }
      else if (hint != null) click(hint);
      else return null;
      SystemClock.sleep(900);
    }
    return input(pkg);
  }

  /** 답을 기다리는 중에 평가 창이 뜨면 닫는다 */
  boolean dismissRate(String pkg) {
    for (String s : screenTexts(pkg)) {
      if (s.length() < 60 && RATE.matcher(s).find()) { Log.i(TAG, "평가 창 닫기(뒤로)"); performGlobalAction(GLOBAL_ACTION_BACK); SystemClock.sleep(600); return true; }
    }
    return false;
  }

  /**
   * 대화방(채널) 고정: 화면 위쪽 제목이 '<이름> 채널'이 아니면 '채널' 버튼으로 목록을 열어 그 채널을 고른다.
   * 실패하면 false → 다른 대화방에 글을 넣지 않도록 호출한 쪽이 멈춘다.
   */
  boolean ensureChannel(String pkg, String name) {
    if (name == null || name.isEmpty()) return true;
    String want = name.trim().toLowerCase();
    for (int tries = 0; tries < 10; tries++) {
      if (abort) return false;
      List<AccessibilityNodeInfo> ns = nodesAll(pkg);
      if (ns.size() < 30) { nudge(); SystemClock.sleep(1500); continue; } // 앱 창이 아직 안 붙었거나, Duet이 채널 이동 뒤 빈 화면 정보를 줌 → 살짝 밀어 깨운다
      AccessibilityNodeInfo menu = null;
      boolean listOpen = false;
      for (AccessibilityNodeInfo n : ns) {
        String l = label(n).replaceAll("[\\s\\u00A0\\u202F]+", " ").trim().toLowerCase(); // 이름과 '채널' 사이가 NBSP일 수 있음
        Rect b = new Rect(); n.getBoundsInScreen(b);
        if (b.top < 320 && l.equals(want + " 채널") && (n.getText() == null || n.getText().length() == 0)) return true; // 제목 버튼(글자 없이 설명만)
        if (l.equals("채널") && b.top < 320) menu = n;
        if (l.equals("채널 목록 닫기")) listOpen = true;
      }
      if (!listOpen) {
        if (menu == null) { SystemClock.sleep(1500); continue; } // 화면 바뀌는 중
        click(menu); SystemClock.sleep(1500);
        ns = nodesAll(pkg);
      }
      AccessibilityNodeInfo pick = null;
      for (AccessibilityNodeInfo n : ns) {
        CharSequence t = n.getText();
        if (t != null && INVISIBLE.matcher(t).replaceAll("").trim().equalsIgnoreCase(want)) { pick = n; break; }
      }
      if (pick == null && !listOpen && tries < 3) continue; // 목록이 아직 안 떴을 수 있음
      if (pick == null) { Log.w(TAG, "채널 목록에 " + name + " 없음"); performGlobalAction(GLOBAL_ACTION_BACK); return false; }
      Log.i(TAG, "채널 이동: " + name);
      click(pick); SystemClock.sleep(2000);
    }
    return false;
  }

  /** 켜져 있으면 안 되는 토글(예: Perplexity Computer 모드)을 끈다. ids: 리소스 ID 끝부분, 쉼표 구분 */
  void ensureOff(String pkg, String ids) {
    if (ids == null || ids.isEmpty()) return;
    AccessibilityNodeInfo r = root(pkg);
    if (r == null) return;
    for (AccessibilityNodeInfo n : all(r)) {
      String id = n.getViewIdResourceName();
      if (id == null || !n.isCheckable() || !n.isChecked()) continue;
      for (String want : ids.split(",")) {
        if (!want.trim().isEmpty() && id.endsWith(want.trim())) { Log.i(TAG, "끄기: " + id); click(n); SystemClock.sleep(700); }
      }
    }
  }

  static final Pattern LOGIN = Pattern.compile(
      "(?i)(로그인|Google로 계속|이메일로 계속|카카오로 시작|휴대폰 번호로 시작|sign in|log in|continue with google|계정으로 계속)");

  /** 로그인·가입 화면이면 입력하지 않는다(이메일 칸에 질문을 넣는 사고 방지). */
  boolean onLoginScreen(String pkg) {
    int hits = 0;
    for (String s : screenTexts(pkg)) if (s.length() < 40 && LOGIN.matcher(s).find()) hits++;
    return hits >= 1 && !hasChatHistory(pkg);
  }

  /** 대화가 이미 있는 화면이면(긴 글이 여럿) 로그인 화면이 아니다. 메뉴의 '로그인' 글자 오탐 방지. */
  private boolean hasChatHistory(String pkg) {
    int longs = 0;
    for (String s : screenTexts(pkg)) if (s.length() >= 60) longs++;
    return longs >= 2;
  }

  /** 응답 생성 중(멈춤 버튼이 보임)인지 */
  boolean busy(String pkg) {
    AccessibilityNodeInfo r = root(pkg);
    if (r == null) return false;
    for (AccessibilityNodeInfo n : all(r)) {
      String s = label(n);
      if (!s.isEmpty() && s.length() < 30 && STOP.matcher(s).find() && n.isVisibleToUser()) return true;
    }
    return false;
  }

  // ---------- 동작 ----------

  /** 휴대폰 조작권을 사용자에게 돌려준다: 지금 어떤 앱 화면이든 홈 화면으로.
   *  접근성 서비스는 끄지 않는다(disableSelf를 하면 /on·다음 명령을 쓰려면 설정에서 다시 켜야 한다). */
  boolean goHome() {
    try {
      boolean ok = performGlobalAction(GLOBAL_ACTION_HOME);
      Log.i(TAG, "goHome " + ok);
      return ok;
    } catch (Throwable t) {
      Log.w(TAG, "goHome: " + t);
      return false;
    }
  }

  /** 앱을 앞으로. 기존 대화 화면을 유지하도록 새 작업을 만들지 않는다.
   *  launch: 실행할 앱, pkg: 실제로 화면에 뜨는 앱(Gemini는 구글 앱 안에서 뜬다) */
  boolean open(String launch, String pkg, long timeoutMs) {
    Intent i = getPackageManager().getLaunchIntentForPackage(launch);
    if (i == null) { Log.w(TAG, "no launcher: " + launch); return false; }
    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    for (int attempt = 0; attempt < 2; attempt++) {
      if (abort) return false;
      startActivity(i);
      long end = SystemClock.uptimeMillis() + timeoutMs;
      while (SystemClock.uptimeMillis() < end) {
        if (abort) return false;
        if (pkg.equals(foreground())) return true;
        SystemClock.sleep(300);
      }
      // 시스템 팝업(통신사 경고 등)이 가리면 닫고 한 번 더
      if (abort) return false;
      performGlobalAction(GLOBAL_ACTION_BACK);
      SystemClock.sleep(500);
    }
    return !abort && pkg.equals(foreground());
  }

  boolean type(AccessibilityNodeInfo in, String text) {
    in.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
    in.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    Bundle a = new Bundle();
    a.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
    if (in.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, a) && filled(in, text)) return true;
    // 일부 앱은 SET_TEXT를 무시 → 클립보드 붙여넣기
    ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
    cm.setPrimaryClip(ClipData.newPlainText("relay", text));
    in.performAction(AccessibilityNodeInfo.ACTION_PASTE);
    return filled(in, text);
  }

  private static boolean filled(AccessibilityNodeInfo in, String text) {
    SystemClock.sleep(300);
    in.refresh();
    CharSequence t = in.getText();
    if (t == null) return false;
    String head = text.substring(0, Math.min(10, text.length()));
    return t.toString().replaceAll("\\s+", " ").contains(head.replaceAll("\\s+", " "));
  }

  /** 전송: 앱별 지정 → '보내기' 이름 → 입력창 오른쪽 끝 버튼 → 키보드 엔터.
   *  누른 뒤 입력창이 실제로 비었는지 확인한다(클릭이 '성공'으로 돌아와도 안 보내지는 앱이 있다 → 탭으로 다시). */
  boolean send(String pkg, AccessibilityNodeInfo in, String sendHint) {
    AccessibilityNodeInfo r = root(pkg);
    if (r == null) return false;
    // 긴 글을 넣으면 입력창이 커지며 자리가 바뀐다(노드가 새로 만들어지기도 함) → 지금 입력창을 다시 찾는다
    in.refresh();
    AccessibilityNodeInfo now = input(pkg);
    if (now != null) in = now;
    String typed = in.getText() == null ? "" : in.getText().toString();
    Rect ib = new Rect();
    in.getBoundsInScreen(ib);
    List<AccessibilityNodeInfo> ns = all(r);
    AccessibilityNodeInfo target = null;
    if (sendHint != null && !sendHint.isEmpty()) {
      for (AccessibilityNodeInfo n : ns) {
        String id = n.getViewIdResourceName();
        if ((id != null && id.endsWith(sendHint)) || sendHint.equals(label(n))) { target = n; break; }
      }
    }
    Rect b = new Rect();
    AccessibilityNodeInfo named = null, rightmost = null;
    int bestRight = -1;
    for (AccessibilityNodeInfo n : ns) {
      if (!n.isVisibleToUser() || n.isEditable()) continue;
      n.getBoundsInScreen(b);
      boolean nearInput = b.bottom > ib.top - 150 && b.top < ib.bottom + 150;
      if (!nearInput) continue;
      String s = label(n);
      // 짧은 이름만: '…에게 메시지 보내기' 같은 입력창 설명을 버튼으로 착각하지 않게(Duet)
      if (named == null && !s.isEmpty() && s.length() <= 15 && SEND.matcher(s).find() && !b.contains(ib.centerX(), ib.centerY())) named = n;
      if (n.isClickable() && n.isEnabled() && b.left >= ib.centerX() && b.right > bestRight && b.width() < 300) {
        bestRight = b.right; rightmost = n;
      }
    }
    if (target == null) target = named != null ? named : rightmost;
    if (target == null) Log.i(TAG, "보내기 버튼 후보 없음, 입력창 " + ib.toShortString());
    if (target != null) {
      click(target);
      if (sent(pkg, typed)) return true;
      target.getBoundsInScreen(b);
      Log.i(TAG, "보내기가 안 먹혀 탭으로 다시");
      tap(b.centerX(), b.centerY());
      if (sent(pkg, typed)) return true;
    }
    if (android.os.Build.VERSION.SDK_INT >= 30) {
      AccessibilityNodeInfo cur = input(pkg);
      if (cur != null && cur.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId()) && sent(pkg, typed)) return true;
    }
    return false;
  }

  /** 입력창에서 넣은 글이 사라졌으면(또는 입력창이 없어졌으면) 보내진 것 */
  private boolean sent(String pkg, String typed) {
    String head = norm(typed.length() > 24 ? typed.substring(0, 24) : typed);
    if (head.isEmpty()) return true;
    boolean gone = false;
    for (int i = 0; i < 10; i++) {
      SystemClock.sleep(300);
      AccessibilityNodeInfo cur = input(pkg);
      gone = cur == null;  // 입력창이 잠깐 안 보일 수 있다 → 끝까지 안 보일 때만 보낸 것으로
      if (cur == null) continue;
      CharSequence t = cur.getText();
      if (t == null || !norm(t.toString()).contains(head)) return true;
    }
    return gone;
  }

  private static String norm(String s) { return s.replaceAll("\\s+", " ").trim(); }

  /** 노드 클릭. 안 되면 클릭 가능한 부모, 그래도 안 되면 그 자리 탭. */
  boolean click(AccessibilityNodeInfo n) {
    for (AccessibilityNodeInfo p = n; p != null; p = p.getParent()) {
      if (p.isClickable() && p.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
    }
    Rect b = new Rect();
    n.getBoundsInScreen(b);
    return tap(b.centerX(), b.centerY());
  }

  /** 화면 가운데를 살짝 위로 미는 제스처(누르기 아님). Duet은 실제 터치가 있어야 화면 정보를 새로 준다 */
  void nudge() {
    Path p = new Path();
    p.moveTo(540, 1300);
    p.lineTo(540, 1150);
    GestureDescription g = new GestureDescription.Builder()
        .addStroke(new GestureDescription.StrokeDescription(p, 0, 250)).build();
    dispatchGesture(g, null, null);
  }

  boolean tap(int x, int y) {
    Path p = new Path();
    p.moveTo(x, y);
    GestureDescription g = new GestureDescription.Builder()
        .addStroke(new GestureDescription.StrokeDescription(p, 0, 60)).build();
    final CountDownLatch done = new CountDownLatch(1);
    final boolean[] ok = {false};
    dispatchGesture(g, new GestureResultCallback() {
      @Override public void onCompleted(GestureDescription d) { ok[0] = true; done.countDown(); }
      @Override public void onCancelled(GestureDescription d) { done.countDown(); }
    }, null);
    try { done.await(2, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
    return ok[0];
  }

  private android.view.View keepOn;

  /** 작업 중에만 화면이 꺼지지 않게: 보이지 않는 1px 접근성 오버레이(FLAG_KEEP_SCREEN_ON). */
  void keepScreenOn(final boolean on) {
    final CountDownLatch done = new CountDownLatch(1);
    new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
      android.view.WindowManager wm = getSystemService(android.view.WindowManager.class);
      try {
        if (on && keepOn == null) {
          android.view.WindowManager.LayoutParams lp = new android.view.WindowManager.LayoutParams(1, 1,
              android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
              android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                  | android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                  | android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
              android.graphics.PixelFormat.TRANSLUCENT);
          keepOn = new android.view.View(this);
          wm.addView(keepOn, lp);
        } else if (!on && keepOn != null) {
          wm.removeView(keepOn);
          keepOn = null;
        }
      } catch (Exception e) {
        Log.w(TAG, "keepScreenOn: " + e);
      }
      done.countDown();
    });
    try { done.await(2, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
  }

  /** 대화 목록을 맨 아래로(새 답이 보이게) */
  void scrollToBottom(String pkg) {
    AccessibilityNodeInfo r = root(pkg);
    if (r == null) return;
    boolean clicked = false;
    for (AccessibilityNodeInfo n : all(r)) {
      // 앱의 '맨 아래로' 버튼이 있으면 누른다(Perplexity: 스크롤 동작이 안 먹고 지도 카드에 답이 밀려 내려감)
      CharSequence cd = n.getContentDescription();
      if (!clicked && cd != null && cd.toString().matches("(?i)(맨 )?아래로 스크롤|scroll to bottom")) {
        AccessibilityNodeInfo c = n;
        while (c != null && !c.isClickable()) c = c.getParent();
        if (c != null) clicked = c.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        SystemClock.sleep(400);
      }
      if (n.isScrollable()) {
        for (int k = 0; k < 5 && n.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD); k++) SystemClock.sleep(200);
      }
    }
  }
}
