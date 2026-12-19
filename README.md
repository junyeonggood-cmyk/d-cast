# D-Cast — DMerge Broadcasting

**Put all your AI assistants in one Telegram group chat.** Write one line in the group and Claude, ChatGPT, Gemini, Perplexity, Grok, Meta Muse and Pickle read it, hand work to each other, and post their answers back — in real time, in one place.

D-Cast runs on a spare Android phone. It uses **no AI API keys**: it opens each assistant app, types the message, and reads the answer the way a person would, so it stays inside each app's free tier or the subscription you already pay for.

> [한국어 설명은 아래에 있습니다.](#한국어)

```
 You ──▶ Telegram group ──▶ Hub bot ──▶ D-Cast (Android phone) ──▶ AI assistant apps
                ▲                                │   (Accessibility: type · tap · read)
                └──────────── answers ◀──────────┘
```

## How it works

| Part | What it does | Technology |
|---|---|---|
| Telegram group + hub bot | Where you talk to every assistant at once | Telegram Bot API |
| Receiving messages | D-Cast keeps asking the bot for new messages, so no server is needed | `getUpdates` long polling |
| Driving the apps | Opens an assistant app, fills the input box, presses send, reads the screen text | Android `AccessibilityService` (`ACTION_SET_TEXT`, `ACTION_CLICK`, window content) |
| Knowing an answer is done | Reads the app's notification and waits until the screen text stops changing | `NotificationListenerService` + text stability check |
| Posting back | Each answer becomes a colored card in the group; long answers are posted as a summary with `/full` for the rest | `sendMessage` (HTML) |
| Teamwork | A line in an answer that starts with `@name task` hands that task to another assistant. When all handed-off tasks finish, the lead writes a summary (Conclusion / Key points per member / Decisions needed / Next steps) | Built-in router |

Answers that arrive later (for example a long PC task) are watched for a while and posted as `(이어서)` ("continued") cards.

## Supported assistants (defaults)

| ID | App | Default role | Call with |
|---|---|---|---|
| `duet` | Claude Duet | Lead: splits work and summarizes results | `@duet` `@claude` |
| `chatgpt` | ChatGPT | Writing, ideas, second opinion | `@chatgpt` `@gpt` |
| `gemini` | Gemini | Google services, long-document summaries | `@gemini` |
| `perplexity` | Perplexity | Web search with sources, fact checks | `@perplexity` |
| `grok` | Grok | Real-time news and X trends | `@grok` |
| `muse` | Meta Muse | Shopping, travel and life planning | `@muse` |
| `pickle` | Pickle | Doer: calls, reservations, web errands | `@pickle` |

Korean aliases (`@듀엣`, `@퍼플렉시티`, …) work too. You can rename, re-role, switch off, or add any other chat app from the **Assistants** tab or the config file (see below).

## Requirements

- A spare Android phone (Android 12 / API 31 or later) with the assistant apps installed and signed in. **Use a dedicated phone without banking or payment apps.**
- A PC with JDK 17, Android SDK (`platforms;android-36`, `build-tools;36.0.0`), `adb`, and a bash shell (Git Bash on Windows).
- A Telegram account.

## Setup

1. **Build** (runs the built-in self-tests first):
   ```bash
   export ANDROID_HOME=/path/to/android-sdk   # JAVA_HOME too, if java is not on PATH
   export DCAST_KEYSTORE_PASS=your-password    # creates dcast.keystore on first build and signs with it
   bash build.sh                               # → build/dcast.apk
   ```
2. **Install** on the phone over USB debugging and grant permissions (accessibility, notification access, battery exemption):
   ```bash
   bash setup-phone.sh
   ```
3. **Create the hub bot** in Telegram with [@BotFather](https://t.me/BotFather): `/newbot`, then `/setprivacy` → your bot → **Disable** so the bot can read every message in the group.
4. **Configure**: copy `dcast.config.example.json` to `dcast.config.json`, put your bot token in `hubToken`, then push it to the phone. The file is git-ignored — never paste the token into a chat.
   ```bash
   bash dcast.sh config dcast.config.json
   ```
5. **Claim and bind**: send `/claim` to the bot in a private chat (the first sender becomes the owner; the bot then listens only to the owner). Create a group, add the bot, and send `/bind` there.
6. For Claude Duet, create a channel named `d-cast` in the app (or set `agents.duet.channel` to `""` to skip the channel check).

## Using it

| You write | Result |
|---|---|
| `Plan a weekend date` (no name) | The lead takes it and hands parts to others |
| `@perplexity best ramen near Gangnam` | Only the called assistant(s) answer |
| `@all weekend trip ideas` | Every enabled assistant answers, one after another |
| `/check` | Connection check: opens each app, checks sign-in and input box, sends nothing |
| `/stats` | Today's requests, success/failure, response time per assistant |
| `/full perplexity` | Full text of that assistant's last answer |
| `/status`, `/off muse`, `/on muse`, `/lead grok` | Status, switch an assistant off/on, change the lead |
| `/stop` | Stop immediately: clears queued/waiting tasks, stops answer polling, and returns the phone to the Home screen |

PC helpers: `bash dcast.sh ask "@grok today's news"` (test without Telegram), `bash dcast.sh check`, `bash dcast.sh stats`, `bash dcast.sh log`.

## Configuration

`dcast.config.json` keys: `hubToken`, `lead`, `maxHops` (hand-offs per request, default 4), `timeoutSec` (default 150), `stableSec`, `agents.<id>.{name, role, aliases, enabled, pkg, launch, channel, ignore, skip, off, rule}`, and `custom` (IDs of extra apps you add with `pkg`). `ownerIds` and `chatId` are set by `/claim` and `/bind`.

Per-app tuning lives in `src/com/dmerge/dcast/Config.java` (`DEFAULT_AGENTS`, `DEFAULT_TUNING`): screen text to ignore, buttons to switch off, screen areas to skip. When an app update changes its screen, run `/check` and adjust these values.

## Safety principles

- Dedicated phone, **no banking or payment apps**. D-Cast can read and tap anything on screen through accessibility.
- The hub bot answers **only its owner**. The bot token lives **only in the config file**, never in chats or git.
- Sign-ins, sign-ups and approval buttons (for example starting a PC session) are done **by a person**; D-Cast only announces them.
- Hand-offs count only when `@name` starts a line, and at most **4 per request**, so text read from the web cannot keep triggering the doer assistant.
- Use a swipe or no lock screen and keep the phone on a charger.

## Notes

- This is an independent, unofficial project. Claude, ChatGPT, Gemini, Perplexity, Grok, Meta Muse, Pickle and Telegram are trademarks of their respective owners.
- Automating third-party apps may be restricted by their terms of service. **You are responsible for checking each service's terms** and for how you use this software. Intended for personal use.
- `mockchat/` is a fake assistant app for testing D-Cast without real apps (`bash mockchat/build.sh`, `bash setup-phone.sh --mock`).

License: [MIT](LICENSE) © 2026 DMerge Corp. Fonts: Pretendard, SIL OFL 1.1 ([res/font/OFL.txt](res/font/OFL.txt)).

---

## 한국어

**D-Cast(디머지 브로드캐스팅)는 텔레그램 단톡방 하나에서 원하는 AI 비서 모두와 동시에 실시간으로 대화하게 해 주는 안드로이드 앱입니다.** 단톡방에 한 줄을 쓰면 Claude, ChatGPT, Gemini, Perplexity, Grok, Meta Muse, Pickle이 읽고, 서로 일을 나누고, 답을 다시 방에 올립니다.

AI API 키를 쓰지 않습니다. 휴대폰에서 비서 앱을 사람처럼 직접 열고, 입력하고, 답을 읽기 때문에 각 앱의 무료 사용량이나 이미 쓰고 있는 구독 안에서 돌아갑니다.

### 동작 원리
1. **텔레그램 봇 API**로 만든 허브 봇이 단톡방 글을 받습니다.
2. 휴대폰의 D-Cast가 **롱 폴링(getUpdates)**으로 새 글을 가져옵니다. 따로 서버가 필요 없습니다.
3. **안드로이드 접근성 서비스**로 비서 앱을 열어 입력창에 글을 넣고 보내기를 누릅니다.
4. **알림 리스너**로 비서 앱의 알림을 받고, 화면 글자가 더 이상 바뀌지 않으면 답이 끝난 것으로 봅니다.
5. 답을 **sendMessage**로 단톡방에 색 이름표 카드로 올립니다. 긴 답은 요약만 올리고 `/full`로 전문을 봅니다.
6. 답 속 줄 맨 앞에 `@이름 할 일`이 있으면 그 비서에게 넘기고, 넘긴 일이 모두 끝나면 리더가 "결론 / 멤버별 핵심 / 결정 필요 / 다음 단계"로 정리합니다. 늦게 온 답은 `(이어서)`로 올립니다.

### 설치 요약
`bash build.sh`(ANDROID_HOME·DCAST_KEYSTORE_PASS 설정) → `bash setup-phone.sh` → @BotFather에서 봇 만들기·`/setprivacy` Disable → `dcast.config.example.json`을 `dcast.config.json`으로 복사해 토큰 넣고 `bash dcast.sh config dcast.config.json` → 봇 개인 대화에 `/claim`, 단톡방에 `/bind` → Claude Duet 앱에 `d-cast` 채널 만들기. 단톡방에서는 `@모두`, `@퍼플렉시티`처럼 한국어 이름으로 부를 수 있습니다.

### 지켜야 할 것
- 은행·결제 앱이 없는 전용 휴대폰을 쓰세요. 봇은 주인 말만 듣고, 토큰은 설정 파일에만 둡니다.
- 로그인·가입·승인 버튼은 사람이 직접 누릅니다. 넘기기는 한 요청에 4번까지입니다.
- 비공식 프로젝트이며 각 상표는 각 회사의 것입니다. 각 서비스 이용 약관 확인과 사용 책임은 사용자에게 있습니다.
