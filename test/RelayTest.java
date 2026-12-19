import com.dmerge.dcast.ReplyCollector;
import com.dmerge.dcast.Router;
import com.dmerge.dcast.Router.Agent;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** 순수 로직 자체 점검: java -cp build/test RelayTest (build.sh가 실행) */
public class RelayTest {
  static int fails = 0;

  static void check(boolean ok, String what) {
    System.out.println((ok ? "OK   " : "FAIL ") + what);
    if (!ok) fails++;
  }

  /** Config는 안드로이드 의존이라 여기서 못 불러온다 → 소스에서 기본 조정값 문자열을 꺼낸다 */
  static String defaultTuning(String id, String key) {
    try {
      String head = "{\"" + id + "\", \"" + key + "\", \"";
      for (String l : java.nio.file.Files.readAllLines(java.nio.file.Paths.get("src/com/dmerge/dcast/Config.java"), java.nio.charset.StandardCharsets.UTF_8)) {
        int i = l.indexOf(head);
        if (i >= 0) { String s = l.substring(i + head.length()); return s.substring(0, s.lastIndexOf("\"}")).replace("\\\\", "\\"); }
      }
    } catch (Exception e) { throw new RuntimeException(e); }
    throw new RuntimeException("no tuning " + id + "." + key);
  }

  public static void main(String[] a) {
    Agent grok = new Agent("grok", "Grok", "ai.x.grok", "실시간 정보", Arrays.asList("그록", "grok"));
    Agent duet = new Agent("duet", "Claude Duet", "com.anthropic.aibo", "개발·문서", Arrays.asList("듀엣", "duet", "클로드"));
    Agent pickle = new Agent("pickle", "Pickle", "com.pickle.client", "실행", Arrays.asList("피클", "pickle"));
    Router r = new Router(Arrays.asList(grok, duet, pickle), "duet");

    check(r.targetsForUser("오늘 뭐 할까").equals(Collections.singletonList(duet)), "이름 없으면 리더");
    check(r.targetsForUser("@그록 뉴스 알려줘").equals(Collections.singletonList(grok)), "한글 별칭");
    check(r.targetsForUser("@Grok @피클 둘 다").equals(Arrays.asList(grok, pickle)), "여러 명·대소문자");
    check(r.targetsForUser("@모두 의견?").size() == 3, "@모두");
    pickle.enabled = false;
    check(r.targetsForUser("@피클 전화해").equals(Collections.singletonList(duet)), "꺼진 비서는 리더로");
    pickle.enabled = true;

    List<Router.Handoff> h = r.handoffs(duet, "정리했어요.\n@피클 강남 식당에 7시 2명 예약 전화\n메뉴는 한식\n\n이상입니다.\n@듀엣 자기한테는 안 감");
    check(h.size() == 1 && h.get(0).to == pickle && h.get(0).text.equals("강남 식당에 7시 2명 예약 전화\n메뉴는 한식"), "답변 속 넘기기, 빈 줄에서 끝, 자기 자신 제외");
    check(r.handoffs(grok, "피클(@피클)한테 물어봐요").isEmpty(), "문장 중간 @는 넘기기 아님");

    String p = r.prompt(pickle, "Claude Duet", "예약 전화", Arrays.asList("사용자: 저녁 예약", "Claude Duet: 피클에게 넘김"), 1000);
    check(p.contains("너는 Pickle") && p.contains("@그록(실시간 정보)") && !p.contains("@피클(") && p.endsWith("예약 전화"), "프롬프트 구성");
    String p2 = r.prompt(pickle, "u", "x", Arrays.asList("아주 오래된 줄 1234567890", "최근"), 10);
    check(p2.contains("최근") && !p2.contains("오래된"), "맥락 길이 제한은 최근 것부터");

    ReplyCollector c = new ReplyCollector(Arrays.asList("예전 답변", "보내기"), "오늘 날씨 알려줘", null);
    c.add(Arrays.asList("예전 답변", "오늘 날씨 알려줘", "생각 중…"));
    c.add(Arrays.asList("예전 답변", "오늘 날씨 알려줘", "서울은 맑"));
    c.add(Arrays.asList("오늘 날씨 알려줘", "서울은 맑고 15도입니다.", "우산은 필요 없어요."));
    c.add(Arrays.asList("서울은 맑고 15도입니다.", "우산은 필요 없어요.", "보내기"));
    check(c.text().equals("서울은 맑고 15도입니다.\n우산은 필요 없어요."), "스트리밍 병합·보낸 말·진행표시·기존 글 제외: " + c.text());

    ReplyCollector c2 = new ReplyCollector(Collections.<String>emptyList(), "q", null);
    c2.add(Arrays.asList("1문단", "2문단"));
    c2.add(Arrays.asList("2문단", "3문단", "입력하는 중"));
    c2.dropVanished(Arrays.asList("2문단", "3문단"));
    check(c2.text().equals("1문단\n2문단\n3문단"), "밀려 올라간 문단 유지·사라진 꼬리 정리: " + c2.text());

    String dup = "두 번째 문단입니다. 지난번과 똑같은 긴 답변이 다시 나와도 새 답으로 받아야 합니다.";
    ReplyCollector c3 = new ReplyCollector(Arrays.asList(dup, "AI는 실수할 수 있어요"), "질문입니다 다시 한번", null);
    c3.add(Arrays.asList(dup, "질문입니다 다시 한번", dup, "AI는 실수할 수 있어요"));
    check(c3.text().equals(dup), "보낸 말풍선 아래의 같은 답은 받기, 짧은 고정 문구·위쪽 옛 답은 제외: " + c3.text());

    ReplyCollector c4 = new ReplyCollector(Collections.<String>emptyList(), "q", null);
    c4.add(Arrays.asList("가나", "가나다"));          // 한 화면에 같은 문단의 두 판(갱신 중)
    c4.add(Arrays.asList("가나다라마"));
    check(c4.text().equals("가나다라마"), "덜 자란 판 여러 개 정리: " + c4.text());

    String sentP = "[최근 대화]\n봇: 두 번째 문단입니다.\n\n[요청]\n짧게 한 줄만 부탁해";
    ReplyCollector c5 = new ReplyCollector(Arrays.asList("헤더"), sentP, null);
    c5.add(Arrays.asList("헤더", sentP, "첫 번째 문단입니다. 자료를 정리했습니다.", "두 번째 문단입니다."));
    check(c5.text().equals("첫 번째 문단입니다. 자료를 정리했습니다.\n두 번째 문단입니다."), "보낸 글 중간에 든 문장이 답에 나와도 받기: " + c5.text());

    String same = "받은 요청: 같은 질문. 첫 번째 문단입니다. 자료를 정리해 보았습니다.";
    ReplyCollector c6 = new ReplyCollector(Arrays.asList("같은 질문 다시 보냄", same), "같은 질문 다시 보냄", null);
    c6.add(Arrays.asList("같은 질문 다시 보냄", same)); // 옛 답은 위로 밀려 안 보이고 새 답만 보임
    check(c6.text().equals(same), "옛 답이 밀려나도 같은 새 답 받기: " + c6.text());

    String sent7 = "[AI 비서 단톡방] 너는 Duet\n[사용자의 요청]\n독일 수도 확인 부탁";
    ReplyCollector c7 = new ReplyCollector(Arrays.asList("옛 대화"), sent7, null);
    c7.add(Arrays.asList("옛 대화", "⁨[AI 비서 단톡방] 너는 Duet⁩\n⁨[사용자의 요청]⁩\n⁨독일 수도 확인 부탁⁩", "@퍼플렉시티 독일 수도를 확인해 ⁠주세요."));
    check(c7.text().startsWith("@퍼플렉시티 독일 수도") && !c7.text().contains("[AI 비서"), "보이지 않는 방향 문자가 섞인 보낸 말풍선도 알아봄: " + c7.text());

    String A = ReplyCollector.ACTIONS;
    ReplyCollector c8 = new ReplyCollector(Arrays.asList("옛 답", A), "질문", null);
    c8.add(Arrays.asList("옛 답", A, "질문", "새 답 첫 줄", "새 답 둘째 줄", A, "추천 질문 1", "추천 질문 2"));
    check(c8.text().equals("새 답 첫 줄\n새 답 둘째 줄"), "답 아래 버튼 줄 밑의 추천 질문은 빼고, 위쪽 옛 버튼 줄에선 멈추지 않음: " + c8.text());

    // 사용량 어림·한도 감지
    check(Router.tokens("안녕하세요") == 4 && Router.tokens("hello world!") == 3 && Router.tokens("") == 0, "토큰 어림(한글 0.8, 영문 4자당 1)");
    check(Router.hitLimit("무료 메시지 한도에 도달했습니다. 플랜을 업그레이드하세요.") && Router.hitLimit("You've reached your message limit. Try again in 3 hours."),
        "한도 안내 감지");
    String longAns = "사용 한도라는 말이 들어간 긴 설명입니다. " + new String(new char[400]).replace('\0', '가');
    check(!Router.hitLimit("오늘 서울 날씨는 맑습니다.") && !Router.hitLimit(longAns), "일반 답·긴 답은 한도로 보지 않음");
    Agent gem = new Agent("gemini", "Gemini", "com.google.android.googlequicksearchbox", "요약", Arrays.asList("제미나이"));
    gem.launch = "com.google.android.apps.bard";
    check(new Agent("x", "X", "p.k", "r", Arrays.asList("x")).launch.equals("p.k") && !gem.launch.equals(gem.pkg), "실행 패키지 기본값=화면 패키지");

    // 단톡방엔 요약만, 전문은 비서끼리
    String withSum = "요약: 부산 2박, 호텔 3곳 후보.\n결정 필요: 예산 상한\n\n전문\n" + new String(new char[900]).replace('\0', '가');
    String b1 = Router.brief(withSum, 350);
    check(b1.startsWith("[요약] 부산 2박") && b1.contains("결정 필요") && !b1.contains("가가가") && b1.contains("전문"), "요약 블록만 단톡방에: " + b1);
    check(Router.brief("**요약**\n- 한 줄 결론\n\n본문 길게", 350).startsWith("[요약]\n- 한 줄 결론"), "굵은 글씨 요약 머리글도 알아봄");
    check(Router.brief("짧은 답입니다.", 350).equals("짧은 답입니다."), "짧은 답은 그대로");
    check(Router.more(b1, withSum, "perplexity").endsWith("\n▶ 더보기 /full_perplexity") && !Router.more(b1, withSum, "x").contains("(전문"), "줄인 글 끝에 더보기");
    check(Router.more("짧은 답입니다.", "짧은 답입니다.", "grok").equals("짧은 답입니다."), "안 줄인 글엔 더보기 없음");
    String longNo = "첫 문단입니다.\n" + new String(new char[500]).replace('\0', '나');
    String b3 = Router.brief(longNo, 350);
    check(b3.startsWith("첫 문단입니다.") && b3.length() < 420 && b3.contains("/full"), "요약 없는 긴 답은 문단에서 잘라 /full 안내: " + b3.length());
    check(Router.isSummaryRequest("@듀엣 위 결과 정리해줘") && !Router.isSummaryRequest("@그록 오늘 뉴스"), "정리 요청 알아봄");
    Agent dz = new Agent("duet", "Claude Duet", "com.anthropic.aibo", "리더", Arrays.asList("듀엣"));
    Router rt = new Router(Arrays.asList(dz), "duet");
    String sp = rt.synthPrompt(dz, "부산 출장 준비", Arrays.asList(new String[]{"Perplexity", "날씨 맑음 " + longNo}, new String[]{"Pickle", ""}), 10000);
    check(sp.contains("부산 출장 준비") && sp.contains("■ Perplexity") && sp.contains("(답 없음)") && sp.contains("결정 필요") && sp.contains("나나나나"), "정리 요청 글에 전문·형식 포함");
    String ctx = rt.prompt(dz, "사용자", "정리해줘", Arrays.asList("Perplexity: " + longNo), 10000, 3000);
    check(ctx.contains(longNo.substring(0, 400)) && ctx.contains("요약:"), "정리 요청이면 앞선 답을 길게 붙이고 요약 규칙 안내");

    java.util.regex.Pattern gi = java.util.regex.Pattern.compile(defaultTuning("gemini", "ignore"));
    int junk = 0;
    for (String s : new String[]{"오전 2시", "90%", "4°", "°C", "|", "웨더뉴스", "목요일 • 서울특별시", "높음: 5°  낮음: 2°  강수 확률: 90%", "강수량"}) if (gi.matcher(s).find()) junk++;
    check(junk == 9 && !gi.matcher("서울은 오전 9시에 비가 그칩니다.").find(), "Gemini 날씨 카드 글자 거르기(" + junk + "/9)");
    Agent gm = new Agent("gemini", "Gemini", "g", "요약", Arrays.asList("제미나이"));
    Router r2 = new Router(Arrays.asList(gm, new Agent("perplexity", "Perplexity", "p", "검색", Arrays.asList("퍼플렉시티"))), "gemini");
    check(r2.handoffs(new Agent("gemini", "Gemini", "g", "요약", Arrays.asList("제미나이")), "@제미나이 내가 할 일\n@퍼플렉시티 찾아줘").size() == 1, "자기 자신에게는 넘기지 않음");

    ReplyCollector c9 = new ReplyCollector(Arrays.asList("옛"), "질문", null);
    c9.add(Arrays.asList("옛", "질문", "웹사이트 1개 검색 중", "결정 필요:", "1", "오후 일정", "•", "퍼플: 비 ￼"));
    check(c9.text().equals("결정 필요:\n1. 오후 일정\n• 퍼플: 비"), "목록 기호 줄 붙이기·검색 중 빼기: " + c9.text());
    java.util.regex.Pattern pi = java.util.regex.Pattern.compile(defaultTuning("perplexity", "ignore"));
    check(pi.matcher("newsis").find() && pi.matcher("jeju").find() && !pi.matcher("기온: 8도").find(), "Perplexity 출처 칩(한 단어) 거르기");

    check(Router.promisesFollowUp("이번엔 카드 없이 바로 보냈어요. 끝나면 알려 드릴게요.") && Router.promisesFollowUp("Claude가 다음 제목의 세션에 메시지를 보냈습니다: hello.md")
        && !Router.promisesFollowUp("서울의 수도는 서울입니다.") && !Router.promisesFollowUp("확인"), "나중 결과 약속 알아봄");
    Agent dr = new Agent("duet", "Claude Duet", "a", "리더", Arrays.asList("듀엣"));
    dr.rule = "PC 작업: 기존 세션에 이어서";
    check(new Router(Arrays.asList(dr), "duet").prompt(dr, "사용자", "x", Collections.<String>emptyList(), 1200).contains("PC 작업: 기존 세션"), "비서별 추가 규칙이 머리말에 들어감");

    check(java.util.regex.Pattern.compile(defaultTuning("duet", "ignore")).matcher("Claude가 다음 제목의 세션에 메시지를 보냈습니다: hello.md 파일 생성").find(), "Duet 세션 전송 안내 줄 거르기");

    java.util.regex.Pattern gk = java.util.regex.Pattern.compile(defaultTuning("grok", "ignore"));
    int gj = 0;
    for (String s : new String[]{"AI news today", "𝕏 검색 중", "(AI OR OpenAI) within_time:24h min_faves:500 -filter:replies", "Searching for today's AI news headline"}) if (gk.matcher(s).find()) gj++;
    check(gj == 4 && !gk.matcher("오픈AI, 음성으로 맥 컴퓨터를 조작하는 AI 에이전트 출시.").find(), "Grok 검색 과정 거르기(" + gj + "/4)");

    ReplyCollector c10 = new ReplyCollector(Arrays.asList("옛"), "질문입니다", null);
    c10.add(Arrays.asList("옛", "질문입니다", "오늘 기술 뉴스 주요", "엔비디아 주가 반토막."));
    c10.dropVanished(Arrays.asList("옛", "질문입니다", "9s동안 생각함", "엔비디아 주가 반토막."));
    check(c10.text().equals("엔비디아 주가 반토막."), "보낸 말풍선이 보이면 사라진 단계 제목은 뺌: " + c10.text());

    String sp11 = "[AI 비서 단톡방 · 정리 요청] 너는 Duet\n형식(전체 700자 이내):\n결론: 1~2줄\n멤버별 핵심:\n[사용자 요청]\n맛집 3곳";
    ReplyCollector c11 = new ReplyCollector(Arrays.asList("옛"), sp11, null);
    c11.add(Arrays.asList("옛", "[AI 비서 단톡방 · 정리 요청] 너는 Duet", "형식(전체 700자 이내):", "결론: 1~2줄", "더 보기", "결론: 아직 3곳을 고르지 못했어요.", "멤버별 핵심:"));
    check(c11.text().equals("결론: 아직 3곳을 고르지 못했어요.\n멤버별 핵심:"), "여러 줄로 나뉜 보낸 말풍선 조각은 답에서 뺌: " + c11.text());

    String sp12 = "[AI 비서 단톡방 · 정리 요청] 너는 Claude Duet — 리더(정리 담당)\n아래는 사용자 요청과 결과 전문이야.\n■ Perplexity\n고래불 강남역삼본점: 논현로79길 62.";
    ReplyCollector c12 = new ReplyCollector(Arrays.asList("옛"), sp12, null);
    c12.add(Arrays.asList("옛", sp12.replace("62.", "62 ."), "결론: 고래불로 가요."));
    check(c12.text().equals("결론: 고래불로 가요."), "조금 바뀌어 보인 긴 말풍선도 보낸 글로 봄: " + c12.text());

    java.util.regex.Pattern pk = java.util.regex.Pattern.compile(defaultTuning("pickle", "ignore"));
    int pj = 0;
    for (String s : new String[]{"초대", "친구 초대", "방금 읽음", "3분 전 읽음"}) if (pk.matcher(s).find()) pj++;
    check(pj == 4 && !pk.matcher("저는 말 그대로 밖에서 직접 뛰는 실행 담당이에요!").find() && !pk.matcher("초대장 보내기는 제가 할게요").find(), "Pickle 머리줄·읽음 표시 거르기(" + pj + "/4)");

    check(Router.newPart("작업을 맡겼어요.\n끝나면 알려 드릴게요.", "작업을 맡겼어요.\n끝나면 알려 드릴게요.\n완료: 버그 2개 고쳤어요.").equals("완료: 버그 2개 고쳤어요."), "다시 거둔 글에서 새 줄만");
    check(Router.newPart("같은 답", "같은 답").isEmpty() && Router.newPart(null, "첫 답").equals("첫 답"), "새 줄 없으면 빈 글");

    // /stop 중단 명령과 작업 종료 후 홈 복귀 조건
    check(Router.isStopCommand("/stop") && Router.isStopCommand("/stop@dcast_bot") && Router.isStopCommand("/STOP")
        && Router.isStopCommand("/중단") && Router.isStopCommand("/정지") && Router.isStopCommand("/abort")
        && !Router.isStopCommand("stop") && !Router.isStopCommand("/status") && !Router.isStopCommand("/stopwatch") && !Router.isStopCommand(null),
        "중단 명령 /stop 알아봄");
    check(Router.shouldReturnHome(true, true, false, false) && Router.shouldReturnHome(true, false, false, true) && Router.shouldReturnHome(true, false, true, false)
        && !Router.shouldReturnHome(false, true, true, true) && !Router.shouldReturnHome(true, false, false, false),
        "응답 없음·오류나 정리 끝, 남은 작업 없을 때만 홈으로");

    if (fails > 0) { System.out.println(fails + " FAILED"); System.exit(1); }
    System.out.println("ALL OK");
  }
}
