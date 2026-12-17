package com.dmerge.dcast.mockchat;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * D-Cast 시험용 가짜 AI 비서. 실제 비서 앱처럼:
 * 입력창 + 보내기 버튼, 답은 '생각 중…' 뒤 글자가 조금씩 늘어나며(스트리밍) 두 문단으로 나오고,
 * 그동안 '중지' 버튼이 보인다. 긴 답이면 화면 밖으로 밀려 올라간다.
 */
public class ChatActivity extends Activity {
  LinearLayout list;
  ScrollView sv;
  Button stop;
  final Handler h = new Handler(Looper.getMainLooper());

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    sv = new ScrollView(this);
    list = new LinearLayout(this);
    list.setOrientation(LinearLayout.VERTICAL);
    sv.addView(list);
    root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
    stop = new Button(this);
    stop.setText("중지");
    stop.setVisibility(android.view.View.GONE);
    root.addView(stop);
    LinearLayout bar = new LinearLayout(this);
    final EditText in = new EditText(this);
    in.setHint("메시지 입력");
    bar.addView(in, new LinearLayout.LayoutParams(0, -2, 1));
    Button send = new Button(this);
    send.setText("↑");
    send.setContentDescription("보내기");
    bar.addView(send);
    root.addView(bar);
    setContentView(root);
    bubble("안녕하세요, 테스트 비서예요.", Gravity.START);
    send.setOnClickListener(v -> {
      String q = in.getText().toString();
      if (q.isEmpty()) return;
      in.setText("");
      bubble(q, Gravity.END);
      answer(q);
    });
  }

  TextView bubble(String s, int g) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(16);
    t.setGravity(g);
    t.setPadding(24, 16, 24, 16);
    list.addView(t);
    sv.post(() -> sv.scrollTo(0, list.getHeight()));
    return t;
  }

  void answer(String q) {
    final TextView thinking = bubble("생각 중…", Gravity.START);
    stop.setVisibility(android.view.View.VISIBLE);
    String req = q.contains("요청]") ? q.substring(q.lastIndexOf("요청]") + 4).trim() : q;
    boolean longAns = req.contains("길게");
    final String p1 = "받은 요청: " + req + ". 첫 번째 문단입니다. 자료를 정리해 보았습니다.";
    StringBuilder sb = new StringBuilder("두 번째 문단입니다.");
    if (longAns) for (int i = 0; i < 25; i++) sb.append("\n").append(i + 1).append("번째 줄: 아주 긴 답변이 화면 밖으로 밀려 올라가는지 확인하는 문장.");
    if (req.contains("피클에게")) sb.append("\n\n@피클 테스트 식당에 7시 예약 전화");
    final String p2 = sb.toString();
    h.postDelayed(() -> {
      list.removeView(thinking);
      final TextView t1 = bubble("", Gravity.START);
      stream(t1, p1, 0, () -> {
        TextView t2 = bubble("", Gravity.START);
        stream(t2, p2, 0, () -> stop.setVisibility(android.view.View.GONE));
      });
    }, 1500);
  }

  void stream(final TextView t, final String s, final int i, final Runnable done) {
    if (i >= s.length()) { t.setText(s); done.run(); return; }
    t.setText(s.substring(0, i));
    sv.post(() -> sv.scrollTo(0, list.getHeight()));
    h.postDelayed(() -> stream(t, s, Math.min(s.length() + 1, i + 6), done), 120);
  }
}
