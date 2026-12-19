package com.dmerge.dcast;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 상태 화면. 디머지 홈페이지와 같은 문법: 블랙 #0a0a0a·화이트·회색만, Pretendard, 큰 가는 글자,
 * 굵은 위선으로 구획, 표는 줄마다 #161616 교차, 상태는 색 대신 채움/윤곽선, 블록은 아래에서 떠오르며 등장.
 * 여는 김에 중계도 켠다.
 */
public class MainActivity extends Activity {
  static final int BLACK = 0xff0a0a0a, WHITE = 0xffffffff, SOFT = 0x9effffff, STEP = 0xff161616;
  /** 홈페이지 --rv: cubic-bezier(.2,.7,.2,1) */
  static final PathInterpolator RV = new PathInterpolator(.2f, .7f, .2f, 1f);

  private Typeface light, regular, bold;
  private LinearLayout status, agents, usage;
  private TextView button;
  private boolean showTotal;
  private boolean shown;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    light = getResources().getFont(R.font.pretendard_light);
    regular = getResources().getFont(R.font.pretendard_regular);
    bold = getResources().getFont(R.font.pretendard_bold);

    int m = dp(24);
    // 위: 로고·탭 줄(고정). 아래: 고른 탭의 내용만 스크롤
    LinearLayout head = new LinearLayout(this);
    head.setOrientation(LinearLayout.VERTICAL);
    head.setPadding(m, dp(20), m, 0);
    ImageView logo = new ImageView(this);
    logo.setImageResource(R.drawable.logo_wide);
    logo.setAdjustViewBounds(true);
    logo.setContentDescription("DMerge");
    logo.setScaleType(ImageView.ScaleType.FIT_START);
    head.addView(logo, new LinearLayout.LayoutParams(dp(132), dp(30)));
    TextView kicker = text("D-CAST · DMERGE BROADCASTING", 12, bold, SOFT);
    kicker.setLetterSpacing(.18f);
    head.addView(kicker, lp(dp(20)));

    // ── 상태
    LinearLayout pStatus = page();
    TextView hero = text("AI 비서들과\n한 방에서 일합니다.", 34, light, WHITE);
    hero.setLetterSpacing(-.045f);
    hero.setLineSpacing(0, 1.08f);
    pStatus.addView(hero, lp(0));
    pStatus.addView(text("텔레그램 단톡방의 말을 Duet·ChatGPT·Gemini·Perplexity·Grok·Muse·Pickle에게 전하고, 답을 다시 방에 올립니다.", 15, regular, SOFT), lp(dp(14)));
    pStatus.addView(section("상태"), lp(dp(36)));
    status = new LinearLayout(this);
    status.setOrientation(LinearLayout.VERTICAL);
    pStatus.addView(status, lp(dp(16)));
    button = text("", 16, bold, BLACK);
    button.setGravity(Gravity.CENTER);
    button.setPadding(0, dp(16), 0, dp(16));
    button.setBackgroundColor(WHITE);
    invertOnPress(button);
    button.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
    pStatus.addView(button, lp(dp(16)));
    TextView botToken = ghost("봇 토큰 입력");
    botToken.setOnClickListener(v -> editToken());
    pStatus.addView(botToken, lp(dp(10)));

    // ── 사용량
    LinearLayout pUsage = page();
    LinearLayout tabs = new LinearLayout(this);
    final TextView tToday = tab("오늘"), tTotal = tab("누적");
    tToday.setOnClickListener(v -> { showTotal = false; mark(tToday, tTotal); refresh(); });
    tTotal.setOnClickListener(v -> { showTotal = true; mark(tTotal, tToday); refresh(); });
    mark(tToday, tTotal);
    tabs.addView(tToday);
    LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-2, -2);
    gap.leftMargin = dp(8);
    tabs.addView(tTotal, gap);
    pUsage.addView(tabs, lp(0));
    usage = new LinearLayout(this);
    usage.setOrientation(LinearLayout.VERTICAL);
    pUsage.addView(usage, lp(dp(12)));
    pUsage.addView(text("토큰은 오간 글자 수로 어림한 값입니다. 비서 앱은 실제 사용량을 알려 주지 않습니다.", 12, regular, SOFT), lp(dp(10)));

    // ── 비서
    LinearLayout pAgents = page();
    pAgents.addView(text("눌러서 이름·역할·부르는 이름을 바꾸거나 켜고 끕니다.", 13, regular, SOFT), lp(0));
    agents = new LinearLayout(this);
    agents.setOrientation(LinearLayout.VERTICAL);
    pAgents.addView(agents, lp(dp(12)));
    LinearLayout acts = new LinearLayout(this);
    TextView add = ghost("+ 앱 연결");
    add.setOnClickListener(v -> pickApp());
    TextView chk = ghost("연결 점검");
    chk.setOnClickListener(v -> {
      RelayService s = RelayService.I;
      if (s == null) return;
      s.checkAll(false);
      android.widget.Toast.makeText(this, "앱을 차례로 열어 확인합니다. 결과는 사용량 탭에 표시돼요.", android.widget.Toast.LENGTH_LONG).show();
    });
    acts.addView(add, new LinearLayout.LayoutParams(0, -2, 1f));
    LinearLayout.LayoutParams g2 = new LinearLayout.LayoutParams(0, -2, 1f);
    g2.leftMargin = dp(8);
    acts.addView(chk, g2);
    pAgents.addView(acts, lp(dp(12)));

    // ── 안내
    LinearLayout pInfo = page();
    pInfo.addView(section("단톡방 명령"), lp(0));
    pInfo.addView(text("/status  상태\n/stats  사용량\n/check  연결 점검\n/full 이름  마지막 답 전문\n/on 이름 · /off 이름  켜고 끄기\n/lead 이름  리더 바꾸기", 15, regular, WHITE), lp(dp(16)));
    pInfo.addView(section("부르는 법"), lp(dp(36)));
    pInfo.addView(text("이름 없이 쓰면 리더(Duet)가 받아 일을 나눠 맡기고 결과를 정리합니다. '@그록 …'처럼 이름을 붙이면 그 비서에게 바로 갑니다.", 15, regular, SOFT), lp(dp(16)));
    pInfo.addView(text("© DMerge Corp.", 13, regular, SOFT), lp(dp(48)));

    final LinearLayout[] pages = {pStatus, pUsage, pAgents, pInfo};
    String[] names = {"상태", "사용량", "비서", "안내"};
    final TextView[] tb = new TextView[pages.length];
    final View[] ul = new View[pages.length];
    LinearLayout bar = new LinearLayout(this);
    for (int i = 0; i < pages.length; i++) {
      final int k = i;
      LinearLayout cell = new LinearLayout(this);
      cell.setOrientation(LinearLayout.VERTICAL);
      tb[i] = text(names[i], 15, bold, SOFT);
      tb[i].setGravity(Gravity.CENTER);
      tb[i].setPadding(0, dp(14), 0, dp(12));
      cell.addView(tb[i], new LinearLayout.LayoutParams(-1, -2));
      ul[i] = new View(this);
      ul[i].setBackgroundColor(WHITE);
      cell.addView(ul[i], new LinearLayout.LayoutParams(-1, dp(3)));
      cell.setOnClickListener(v -> showPage(pages, tb, ul, k));
      bar.addView(cell, new LinearLayout.LayoutParams(0, -2, 1f));
    }
    head.addView(bar, lp(dp(16)));
    View rule = new View(this);
    rule.setBackgroundColor(0x33ffffff);
    head.addView(rule, new LinearLayout.LayoutParams(-1, dp(1)));

    LinearLayout body = new LinearLayout(this);
    body.setOrientation(LinearLayout.VERTICAL);
    body.setPadding(m, dp(24), m, dp(40));
    for (LinearLayout p : pages) body.addView(p, lp(0));
    ScrollView sv = new ScrollView(this);
    sv.setFillViewport(true);
    sv.addView(body);

    LinearLayout outer = new LinearLayout(this);
    outer.setOrientation(LinearLayout.VERTICAL);
    outer.setBackgroundColor(BLACK);
    outer.addView(head, new LinearLayout.LayoutParams(-1, -2));
    outer.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
    outer.setOnApplyWindowInsetsListener((v, in) -> {
      android.graphics.Insets s = in.getInsets(android.view.WindowInsets.Type.systemBars());
      v.setPadding(0, s.top, 0, s.bottom); // 글이 상태바 밑으로 비치지 않게 잘라 낸다
      return in;
    });
    setContentView(outer);
    showPage(pages, tb, ul, 0);
    RelayService.start(this);

    // 처음 열 때만 블록이 차례로 떠오른다 (홈페이지 .rv: 24px 아래에서 0.8초, 80ms 간격)
    for (int i = 0; i < pStatus.getChildCount(); i++) {
      View v = pStatus.getChildAt(i);
      v.setAlpha(0f);
      v.setTranslationY(dp(24));
      v.animate().alpha(1f).translationY(0).setDuration(800).setStartDelay(120 + i * 80L).setInterpolator(RV).start();
    }
  }

  private LinearLayout page() {
    LinearLayout p = new LinearLayout(this);
    p.setOrientation(LinearLayout.VERTICAL);
    return p;
  }

  /** 고른 탭만 보이고, 탭 글자는 흰색 + 아래 굵은 선(나머지는 흐린 글자·선 없음) */
  private void showPage(LinearLayout[] pages, TextView[] tb, View[] ul, int k) {
    for (int i = 0; i < pages.length; i++) {
      boolean on = i == k;
      pages[i].setVisibility(on ? View.VISIBLE : View.GONE);
      tb[i].setTextColor(on ? WHITE : SOFT);
      ul[i].setVisibility(on ? View.VISIBLE : View.INVISIBLE);
    }
  }


  private final Runnable tick = new Runnable() {
    @Override public void run() { refresh(); status.postDelayed(this, 2000); }
  };

  @Override protected void onResume() { super.onResume(); status.postDelayed(tick, shown ? 0 : 400); shown = true; }
  @Override protected void onPause() { super.onPause(); status.removeCallbacks(tick); }

  private void refresh() {
    RelayService s = RelayService.I;
    boolean a11y = Driver.I != null;
    status.removeAllViews();
    if (s == null) {
      row(status, 0, "중계", "시작 중…", null);
    } else {
      String tg = s.cfg.hubToken().isEmpty() ? "봇 토큰 없음"
          : System.currentTimeMillis() - s.tgOkAt < 70_000 ? "연결됨 · 메시지 받는 중" // 받기는 50초씩 기다리므로 70초 안에 성공했으면 연결됨
          : s.tgFail ? "끊김 · 다시 연결 중" : "연결 중…";
      String room = s.cfg.hubToken().isEmpty() ? "—" : s.cfg.chatId() == 0 ? "미연결 · /bind 필요" : "연결됨";
      String work = s.queued.get() + "건" + (s.driving.isEmpty() ? "" : " · 지금 " + s.driving);
      row(status, 0, "텔레그램", tg, null);
      row(status, 1, "단톡방", room, null);
      row(status, 2, "화면 조작", a11y ? "연결됨" : "꺼짐 · 접근성 권한 필요", null);
      row(status, 3, "대기 작업", work, null);
      String ln = s.cfg.lead();
      for (Router.Agent a : s.cfg.agents()) if (a.id.equals(ln)) ln = a.name;
      row(status, 4, "리더", ln, null);
    }
    button.setVisibility(a11y ? View.GONE : View.VISIBLE);
    button.setText("접근성 권한 켜기");

    agents.removeAllViews();
    usage.removeAllViews();
    if (s != null) {
      int i = 0;
      for (Router.Agent a : s.cfg.agents()) {
        String lead = a.id.equals(s.cfg.lead()) && !a.role.startsWith("리더") ? "리더 · " : "";
        View v = row(agents, i, a.name, lead + a.role, a.enabled);
        v.setOnClickListener(x -> edit(a.id));
        org.json.JSONObject st = s.stats.of(a.id);
        String f = s.stats.flag(a.id);
        row(usage, i++, a.name, Stats.line(st.optJSONObject(showTotal ? "total" : "today")) + (f.isEmpty() ? "" : "\n" + f), null, true);
      }
    }
  }

  // ---------- 설정 ----------

  /** 텔레그램 봇 토큰(hubToken) 입력: 저장하고 받기를 바로 다시 시작한다 */
  private void editToken() {
    final RelayService s = RelayService.I;
    if (s == null) {
      android.widget.Toast.makeText(this, "중계를 시작하는 중이에요. 잠시 뒤 다시 눌러 주세요.", android.widget.Toast.LENGTH_SHORT).show();
      return;
    }
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setPadding(dp(20), dp(8), dp(20), 0);
    final android.widget.EditText input = field(box, "봇 토큰 (@BotFather 에게 받은 값)", s.cfg.hubToken());
    input.setSingleLine(true);
    final android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(this)
        .setTitle("봇 토큰 입력")
        .setMessage("텔레그램 @BotFather 에게 받은 봇 토큰을 붙여 넣으세요. 저장하면 텔레그램 연결을 다시 시작합니다.")
        .setView(box)
        .setNegativeButton("취소", null)
        .setPositiveButton("저장", null)
        .create();
    dlg.show();
    dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
      String tok = input.getText().toString().trim();
      if (tok.matches(".*\\s.*")) {
        android.widget.Toast.makeText(this, "토큰에 공백이 있어요. 다시 확인해 주세요.", android.widget.Toast.LENGTH_SHORT).show();
        return;
      }
      s.setHubToken(tok);
      dlg.dismiss();
      android.widget.Toast.makeText(this, tok.isEmpty() ? "봇 토큰을 지웠어요." : "봇 토큰을 저장했어요.", android.widget.Toast.LENGTH_SHORT).show();
      refresh();
    });
  }

  /** 비서 한 명 설정: 이름·역할·부르는 이름, 켜기/끄기, 리더 지정, 연결 해제(직접 연결한 앱만) */
  private void edit(String id) {
    final RelayService s = RelayService.I;
    if (s == null) return;
    Router.Agent a = null;
    for (Router.Agent x : s.cfg.agents()) if (x.id.equals(id)) a = x;
    if (a == null) return;
    final Router.Agent ag = a;
    final android.app.Dialog dlg = new android.app.Dialog(this, android.R.style.Theme_Material_NoActionBar_Fullscreen);
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setPadding(dp(24), dp(48), dp(24), dp(32));
    box.setBackgroundColor(BLACK);
    TextView kick = text("AGENT SETTINGS", 12, bold, SOFT);
    kick.setLetterSpacing(.18f);
    box.addView(kick);
    TextView h = text(ag.name, 34, light, WHITE);
    h.setLetterSpacing(-.045f);
    box.addView(h, lp(dp(10)));
    box.addView(text(ag.pkg.equals(ag.launch) ? ag.pkg : ag.launch + " → " + ag.pkg, 12, regular, SOFT), lp(dp(6)));

    final android.widget.EditText name = field(box, "이름 (단톡방에 [이름]으로 표시)", ag.name);
    final android.widget.EditText role = field(box, "역할 (다른 비서들에게 소개되는 담당 업무)", ag.role);
    final android.widget.EditText ali = field(box, "부르는 이름 (쉼표로 구분, @뒤에 쓰는 말)", android.text.TextUtils.join(",", ag.aliases));

    final boolean[] on = {ag.enabled};
    final TextView tg = ghost("");
    Runnable paint = () -> {
      tg.setText(on[0] ? "켜짐 — 눌러서 끄기" : "꺼짐 — 눌러서 켜기");
      GradientDrawable g = new GradientDrawable();
      if (on[0]) g.setColor(WHITE); else g.setStroke(dp(1), WHITE);
      tg.setBackground(g);
      tg.setTextColor(on[0] ? BLACK : WHITE);
    };
    paint.run();
    tg.setOnClickListener(v -> { on[0] = !on[0]; paint.run(); });
    box.addView(tg, lp(dp(28)));

    boolean isLead = ag.id.equals(s.cfg.lead());
    TextView lead = ghost(isLead ? "리더(이름 없이 보낸 말을 받음)" : "리더로 지정");
    lead.setEnabled(!isLead);
    lead.setOnClickListener(v -> { s.cfg.put("lead", ag.id); lead.setText("리더(이름 없이 보낸 말을 받음)"); lead.setEnabled(false); });
    box.addView(lead, lp(dp(10)));

    TextView save = solid("저장");
    save.setOnClickListener(v -> {
      String nm = name.getText().toString().trim();
      if (!nm.isEmpty()) s.cfg.setAgent(ag.id, "name", nm);
      s.cfg.setAgent(ag.id, "role", role.getText().toString().trim());
      s.cfg.setAgent(ag.id, "aliases", ali.getText().toString().replace("@", "").replaceAll("\\s*,\\s*", ",").trim());
      s.cfg.setAgent(ag.id, "enabled", on[0]);
      dlg.dismiss();
      refresh();
    });
    box.addView(save, lp(dp(28)));

    LinearLayout low = new LinearLayout(this);
    TextView back = ghost("닫기");
    back.setOnClickListener(v -> dlg.dismiss());
    low.addView(back, new LinearLayout.LayoutParams(0, -2, 1f));
    TextView extra = ghost(Config.isDefault(ag.id) ? "기본값으로" : "연결 해제");
    extra.setOnClickListener(v -> {
      if (Config.isDefault(ag.id)) s.cfg.resetAgent(ag.id);
      else { s.cfg.removeCustom(ag.id); if (ag.id.equals(s.cfg.lead())) s.cfg.put("lead", "duet"); }
      dlg.dismiss();
      refresh();
    });
    LinearLayout.LayoutParams g = new LinearLayout.LayoutParams(0, -2, 1f);
    g.leftMargin = dp(8);
    low.addView(extra, g);
    box.addView(low, lp(dp(10)));

    dlg.setContentView(insetScroll(box));
    dlg.show();
  }

  /** 설치된 앱 중 하나를 비서로 연결 */
  private void pickApp() {
    final RelayService s = RelayService.I;
    if (s == null) return;
    java.util.Set<String> used = new java.util.HashSet<>();
    for (Router.Agent a : s.cfg.agents()) { used.add(a.pkg); used.add(a.launch); }
    android.content.pm.PackageManager pm = getPackageManager();
    Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
    final java.util.List<String[]> apps = new java.util.ArrayList<>();
    for (android.content.pm.ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
      String p = ri.activityInfo.packageName;
      if (used.contains(p) || p.equals(getPackageName()) || p.startsWith("com.samsung.") || p.startsWith("com.sec.") || p.equals("org.telegram.messenger")) continue;
      apps.add(new String[]{ri.loadLabel(pm).toString(), p});
    }
    java.util.Collections.sort(apps, (x, y) -> x[0].compareTo(y[0]));
    final android.app.Dialog dlg = new android.app.Dialog(this, android.R.style.Theme_Material_NoActionBar_Fullscreen);
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setPadding(dp(24), dp(48), dp(24), dp(32));
    TextView kick = text("CONNECT APP", 12, bold, SOFT);
    kick.setLetterSpacing(.18f);
    box.addView(kick);
    TextView h = text("어떤 앱을\n비서로 연결할까요?", 30, light, WHITE);
    h.setLetterSpacing(-.045f);
    box.addView(h, lp(dp(10)));
    box.addView(text("연결한 뒤 로그인과 첫 화면 안내를 마쳐 두면, 단톡방에서 @이름 으로 부를 수 있습니다. 은행·결제 앱은 연결하지 마세요.", 13, regular, SOFT), lp(dp(10)));
    LinearLayout list = new LinearLayout(this);
    list.setOrientation(LinearLayout.VERTICAL);
    int i = 0;
    for (final String[] ap : apps) {
      View v = row(list, i++, ap[0], ap[1], null, true);
      v.setOnClickListener(x -> { String id = s.cfg.addCustom(ap[0], ap[1]); dlg.dismiss(); refresh(); edit(id); });
    }
    if (apps.isEmpty()) list.addView(text("연결할 수 있는 다른 앱이 없습니다.", 15, regular, SOFT));
    box.addView(list, lp(dp(20)));
    TextView back = ghost("닫기");
    back.setOnClickListener(v -> dlg.dismiss());
    box.addView(back, lp(dp(20)));
    dlg.setContentView(insetScroll(box));
    dlg.show();
  }

  /** 상태바·내비게이션 바에 가리지 않게 여백을 주는 스크롤 */
  private ScrollView insetScroll(View content) {
    ScrollView sv = new ScrollView(this);
    sv.setBackgroundColor(BLACK);
    sv.setOnApplyWindowInsetsListener((v, in) -> {
      android.graphics.Insets s = in.getInsets(android.view.WindowInsets.Type.systemBars());
      v.setPadding(0, s.top, 0, s.bottom);
      return in;
    });
    sv.addView(content);
    return sv;
  }

  private android.widget.EditText field(LinearLayout box, String label, String value) {
    box.addView(text(label, 13, bold, SOFT), lp(dp(24)));
    android.widget.EditText e = new android.widget.EditText(this);
    e.setText(value);
    e.setTextSize(16);
    e.setTypeface(regular);
    e.setTextColor(WHITE);
    e.setHintTextColor(SOFT);
    e.setPadding(dp(14), dp(12), dp(14), dp(12));
    GradientDrawable g = new GradientDrawable();
    g.setColor(STEP);
    g.setStroke(dp(1), 0x33ffffff);
    e.setBackground(g);
    box.addView(e, lp(dp(8)));
    return e;
  }

  /** 흰 채움 버튼 (누르는 동안 반전) */
  private TextView solid(String s) {
    TextView b = text(s, 16, bold, BLACK);
    b.setGravity(Gravity.CENTER);
    b.setPadding(0, dp(16), 0, dp(16));
    b.setBackgroundColor(WHITE);
    invertOnPress(b);
    return b;
  }

  /** 윤곽선 버튼 */
  private TextView ghost(String s) {
    TextView b = text(s, 15, bold, WHITE);
    b.setGravity(Gravity.CENTER);
    b.setPadding(dp(12), dp(14), dp(12), dp(14));
    GradientDrawable g = new GradientDrawable();
    g.setStroke(dp(1), WHITE);
    b.setBackground(g);
    return b;
  }

  private TextView tab(String s) {
    TextView t = text(s, 13, bold, WHITE);
    t.setLetterSpacing(.06f);
    t.setPadding(dp(14), dp(6), dp(14), dp(6));
    return t;
  }

  /** 고른 탭=흰 채움, 나머지=윤곽선 */
  private void mark(TextView on, TextView off) {
    GradientDrawable a = new GradientDrawable(); a.setColor(WHITE);
    GradientDrawable b = new GradientDrawable(); b.setStroke(dp(1), WHITE);
    on.setBackground(a); on.setTextColor(BLACK);
    off.setBackground(b); off.setTextColor(WHITE);
  }

  /** 표 한 줄. on이 있으면 오른쪽에 상태 라벨: 켜짐=흰 채움, 꺼짐=윤곽선 */
  private View row(LinearLayout parent, int i, String key, String value, Boolean on) { return row(parent, i, key, value, on, on != null); }

  /** stack: 이름 위·내용 아래로 쌓기(긴 내용), 아니면 이름|내용 한 줄 */
  private View row(LinearLayout parent, int i, String key, String value, Boolean on, boolean stack) {
    LinearLayout r = new LinearLayout(this);
    r.setOrientation(LinearLayout.HORIZONTAL);
    r.setGravity(Gravity.CENTER_VERTICAL);
    r.setPadding(dp(16), dp(14), dp(16), dp(14));
    if (i % 2 == 0) r.setBackgroundColor(STEP);
    LinearLayout col = new LinearLayout(this);
    col.setOrientation(stack ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
    TextView k = text(key, stack ? 17 : 14, bold, stack ? WHITE : SOFT);
    if (!stack) k.setMinWidth(dp(96));
    col.addView(k);
    col.addView(text(value, stack ? 13 : 15, regular, stack ? SOFT : WHITE));
    r.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
    if (on != null) {
      TextView tag = text(on ? "ON" : "OFF", 11, bold, on ? BLACK : WHITE);
      tag.setLetterSpacing(.12f);
      tag.setPadding(dp(10), dp(4), dp(10), dp(4));
      GradientDrawable g = new GradientDrawable(); // 각진 라벨 (둥근 모서리 쓰지 않음)
      if (on) g.setColor(WHITE); else g.setStroke(dp(1), WHITE);
      tag.setBackground(g);
      r.addView(tag);
    }
    parent.addView(r);
    return r;
  }

  /** 홈페이지 .sv 구획: 굵은 위선 + 작은 제목 */
  private View section(String title) {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(LinearLayout.VERTICAL);
    View line = new View(this);
    line.setBackgroundColor(WHITE);
    l.addView(line, new LinearLayout.LayoutParams(-1, dp(2)));
    TextView t = text(title, 22, bold, WHITE);
    t.setLetterSpacing(-.02f);
    l.addView(t, lp(dp(16)));
    return l;
  }

  /** 홈페이지 버튼 hover처럼 누르는 동안 흑백이 뒤집힌다 */
  private static void invertOnPress(TextView v) {
    v.setOnTouchListener((view, e) -> {
      boolean down = e.getAction() == MotionEvent.ACTION_DOWN;
      if (down || e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
        v.setBackgroundColor(down ? BLACK : WHITE);
        v.setTextColor(down ? WHITE : BLACK);
        v.setOutlineProvider(null);
        if (down) { GradientDrawable g = new GradientDrawable(); g.setColor(BLACK); g.setStroke(2, WHITE); v.setBackground(g); }
      }
      return false;
    });
  }

  private TextView text(String s, float sp, Typeface tf, int color) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(sp);
    t.setTypeface(tf);
    t.setTextColor(color);
    t.setLineSpacing(0, 1.4f);
    return t;
  }

  private LinearLayout.LayoutParams lp(int top) {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
    p.topMargin = top;
    return p;
  }

  private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
