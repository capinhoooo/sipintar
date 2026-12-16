# Si Pintar API Contract

Base URL (dev): `http://localhost:8000` on the host, and the same URL from a phone or emulator after `adb reverse tcp:8000 tcp:8000`.
All bodies are JSON, `snake_case`, except the three upload endpoints, which take `multipart/form-data`. Timestamps are ISO 8601 UTC (`2026-11-19T12:00:00Z`). Dates are `YYYY-MM-DD` in the user's timezone.
Auth: `Authorization: Bearer <token>` on every endpoint except `/health`, `/topics`, `/auth/*`, `/email/unsubscribe`.

Errors always look like `{"detail": "Pesan error yang bisa ditampilkan ke pengguna"}` with a proper status code (400, 401, 404, 409, 413, 415, 422, 429, 502, 503). Never leak stack traces. Error messages are in Bahasa Indonesia.

- `413` body too large (JSON bodies max 1 MB; upload limits per endpoint below).
- `415` upload is not an accepted file type (checked from the file's magic bytes, not the declared content type).
- `502` Groq failed or returned unusable output. `503` AI (or email) is not configured on the server.

AI endpoints are rate limited per user (429):

| Kind | Endpoints | Limit |
|------|-----------|-------|
| chat | `POST /chats/{id}/messages`, `POST /chats` with `seed` | 10/min, 200/day |
| quiz | `POST /quizzes` | 4/min, 40/day |
| explain | `POST /quizzes/{id}/explain` | 10/min, 100/day |
| vision | `POST /vision/extract` | 5/min, 40/day |
| pdf | `POST /sources/pdf` | 3/min, 20/day |
| lecture | `POST /lectures` | 2 per 10 min, 6/day |

## Identity (no passwords)

Students identify with name + email, verified by a 4-digit code sent via Gmail. The token is stored on the device.

### POST /auth/start
```json
{ "name": "Rina", "email": "rina@kampus.ac.id", "timezone": "Asia/Jakarta" }
```
`200 {"status": "code_sent", "expires_in": 600}`. Creates the user if new (name/timezone updated if existing). Rate limit: 3 per email per 10 min, 10 per email per 24 h, 10 per IP per hour (429).

### POST /auth/verify
```json
{ "email": "rina@kampus.ac.id", "code": "4829" }
```
`200 {"token": "<opaque>", "user": User}`. `code` must match `^\d{4}$` (422 `"Kode harus 4 digit angka."` otherwise). Code expires in 10 min, max 5 attempts, single use. Wrong code: 400.

### POST /auth/logout
Revokes the current token. `204`.

## User

```json
User = {
  "id": "uuid",
  "name": "Rina",
  "email": "rina@kampus.ac.id",
  "timezone": "Asia/Jakarta",
  "daily_goal_xp": 30,            // one of 10, 20, 30, 50
  "reminder_hour": 19,            // 0..23 local time
  "notify_streak": true,
  "notify_quiz_result": true,
  "notify_weekly": true,
  "vacation_start": "2026-11-21" | null,   // set only while a vacation is running
  "vacation_end": "2026-11-23" | null,     // last vacation day, inclusive
  "vacation_uses_left": 2,                 // 0..2, activations left in the rolling 183 days
  "created_at": "..."
}
```

- `GET /me` returns `User`.
- `PATCH /me` with any subset of `name, daily_goal_xp, reminder_hour, timezone, notify_streak, notify_quiz_result, notify_weekly`. Returns `User`.
- `DELETE /me` deletes the user and all their data. `204`.

### Mode Libur (vacation)

- `POST /me/vacation` `{ "days": 3 | 7 | 14 }` starts a vacation today (today through today + days - 1). Returns `User`.
  - `409` `"Mode Libur sedang aktif."` while one is running.
  - `409` when 2 vacations already started in the rolling 183 days (`vacation_uses_left` is 0).
- `DELETE /me/vacation` ends it: today becomes a normal day again (the vacation's last day becomes yesterday). Returns `User`. `409` `"Mode Libur sedang tidak aktif."` if none is running. Cancelling on the start day removes the vacation entirely and does not use up quota.
- Effects while on vacation: vacation days never count as missed days (the streak does not break and freezes are not used); streak reminder, quiz result and weekly recap emails are skipped; on activation every review card's `due_date` moves forward by `days` (ending early moves them back by the unused days, never before today); leaderboard entries show `on_vacation: true`. Earning XP during a vacation still extends the streak normally.

## Topics

`GET /topics` returns a static list:
```json
[{ "id": "pemrograman", "name": "Pemrograman", "description": "Logika, algoritma, OOP, dan bahasa pemrograman.", "emoji": "💻" }]
```
IDs: `pemrograman`, `basis-data`, `jaringan-komputer`, `sistem-informasi`, `struktur-data`, `kecerdasan-buatan`.

## Progress (gamification)

`GET /me/progress`:
```json
{
  "xp_total": 1240,
  "level": 7,
  "level_xp": 190,             // XP earned inside the current level
  "level_xp_needed": 350,      // XP span of the current level (50 * level)
  "streak_current": 5,
  "streak_longest": 12,
  "streak_freezes": 1,         // 0..2
  "streak_extended_today": true,
  "today_xp": 22,
  "daily_goal_xp": 30,
  "week": [ { "date": "2026-11-13", "xp": 30 }, ... 7 items, oldest first, ending today ],
  "quests": [ Quest, Quest, Quest ],
  "badges": [ Badge, ... all badges, earned or not ],
  "topics_progress": [ { "topic_id": "pemrograman", "quizzes_done": 3, "best_score": 90, "questions_asked": 12 } ],
  "streak_repair_available": false   // true: show the Home banner, details in GET /me/streak-repair
}
Quest = { "id": "earn_xp", "title": "Kumpulkan 30 XP", "progress": 22, "target": 30, "done": false }
Badge = { "id": "streak_7", "title": "Seminggu Penuh", "description": "Belajar 7 hari berturut-turut", "emoji": "🔥", "earned_at": "..." | null }
```

### Rules
- **XP**: chat question +2 (max 20 XP/day from chat). Quiz: +10 per correct answer times difficulty multiplier (easy 1.0, medium 1.5, hard 2.0, rounded), +20 bonus for a perfect score. Grading a review card: +2.
- **Level**: level `n` needs `50 * n` XP to clear (level 1 spans 0..50, level 2 spans 50..150, ...). Start at level 1.
- **Streak**: any XP-earning action on a local day extends the streak (once per day). A missed day consumes one freeze if available; otherwise the streak resets to 0 before the new day's action makes it 1. Every 7th streak day grants a freeze (max 2). Vacation days are never missed days.
- **Daily quests** (reset at local midnight, same 3 for everyone): `earn_xp` (reach daily goal), `finish_quiz` (complete 1 quiz), `ask_questions` (ask 3 questions in chat).
- **Badges**: `first_question`, `first_quiz`, `perfect_score`, `hard_mode` (pass a hard quiz with 80%+), `streak_3`, `streak_7`, `streak_30`, `xp_500`, `xp_1000`, `explorer` (used all 6 topics).

Every XP-awarding response includes a `reward` object:
```json
Reward = { "xp_awarded": 25, "streak_current": 6, "streak_extended": true, "level": 7, "leveled_up": false, "new_badges": [Badge], "quests_completed": [Quest], "streak_repaired": false }
```
`streak_repaired` is `true` only on the quiz submit response that completes a streak repair.
Rewards also carry `rank_up` (`{ "topic_id", "tier", "first_rating" }` when a quiz or card grade lifts a topic to a tier it never held, else `null`) and `race_freeze_awarded` (`true` on the action that first passes last week's XP total this week and earned a freeze).

### Pulihkan streak (streak repair)

When a streak of 3 or more days breaks (more missed days than freezes) and no repair was used in the last 30 days, the user gets one offer, valid only on the local day the break is detected (when the app calls `/me/progress` or `/me/streak-repair`, on the first XP action, or at the reminder hour). Each quiz submitted that day counts; at 2 quizzes the streak becomes the lost streak + 1 (today counts), e.g. 14 → 15.

`GET /me/streak-repair`:
```json
{ "available": true, "lost_streak": 14, "quizzes_done": 1, "quizzes_needed": 2, "expires_at": "2026-11-21T16:59:59Z", "repaired": false }
```
When there is no offer: `{ "available": false, "lost_streak": null, "quizzes_done": 0, "quizzes_needed": 2, "expires_at": null, "repaired": false }`. `repaired` is `true` for the rest of the day a repair completed (show the success state). `expires_at` is the last second of the user's local day.

## Pangkatku (personal rank)

`GET /me/rank`:
```json
{
  "overall": { "score": 70, "tier": "Mahir", "rated_topics": 2 },
  "topics": [ { "topic_id": "basis-data", "rated": true, "score": 81, "tier": "Ahli", "answers": 15, "answers_needed": 10,
                "idle_days": 8, "days_until_drop": 1, "next_tier": "Master", "points_to_next": 9, "focus": ["Normalisasi"] } ],
  "race": { "this_week": [30, 125, 220, null, null, null, null], "last_week": [0, 95, 95, 95, 95, 95, 95],
            "has_opponent": true, "beat_last_week": true, "freeze_awarded": true }
}
```
- Tiers: Pemula 0..19, Dasar 20..39, Cakap 40..59, Mahir 60..79, Ahli 80..89, Master 90..100. A topic is rated after 10 answered quiz questions in the last 30 days; its mastery is then stored and kept after answers leave the window.
- Fading: after 7 idle days (no quiz or card grade in the topic; Mode Libur days excluded) the score drops 2 points per idle day. Practicing once resets it. `days_until_drop` counts idle days until the next tier loss (`null` at Pemula).
- Overall: mean of rated topic scores. Race: cumulative XP Monday..Sunday on the student's calendar; passing last week (only if it had at least 30 XP) grants one streak freeze per week, max 2 freezes.
- Reminder `rank_drop`: when a topic will lose a tier within 2 days, an email and a phone notification at the reminder hour, even on study days, once per topic and drop date, under `notify_streak`.

## Leaderboard

`GET /leaderboard` (weekly, Monday 00:00 Asia/Jakarta reset):
```json
{ "week_start": "2026-11-16", "entries": [ { "rank": 1, "name": "Rina", "xp": 340, "is_me": true, "on_vacation": false } ], "me": { "rank": 1, "xp": 340 } }
```
Top 20. Names only, never emails. `on_vacation` marks users currently in Mode Libur (no rank protection).

## Chat

```json
Conversation = { "id": "uuid", "topic_id": "basis-data", "title": "Apa itu normalisasi?", "last_message": "Normalisasi adalah...", "updated_at": "...", "message_count": 4, "mode": "normal" | "tutor", "hint_level": 0 }
Message = { "id": "uuid", "role": "user" | "assistant", "content": "markdown text", "created_at": "..." }
```

- `GET /chats?topic_id=<optional>` returns `Conversation[]`, newest first.
- `POST /chats` `{ "topic_id": "basis-data", "mode": "normal" | "tutor", "seed": "optional first question, max 2000 chars" }` returns `Conversation`. `mode` defaults to `normal`.
  - Without `seed`: title empty until the first message.
  - With `seed`: the server answers it right away (counts toward the chat rate limit) and returns the conversation with `message_count: 2` and the title set from the seed. No XP is awarded for the seed. If Groq fails, nothing is created (502/503).
- `PATCH /chats/{id}` `{ "mode": "normal" | "tutor" }` returns `Conversation`. Changing the mode resets `hint_level` to 0.
- `GET /chats/{id}` returns `{ "conversation": Conversation, "messages": Message[] }`.
- `POST /chats/{id}/messages` `{ "content": "...", "mode": "normal" | "simpler" | "example", "intent": "hint" | "reveal" | null }` returns `{ "user_message": Message, "assistant_message": Message, "reward": Reward, "hint_level": 0 }`.
  - `simpler` asks the model to re-explain its previous answer more simply; `example` asks for concrete examples. For these two modes `content` may be empty; the server builds the instruction and stores a readable user message ("Jelaskan lebih sederhana" / "Beri contoh").
  - Title is set from the first question (max 60 chars).
  - Content max 2000 chars. Context window: last 20 messages.
  - The system prompt keeps the AI on the topic, answers in Bahasa Indonesia, uses markdown, and politely redirects off-topic requests.
  - **Mode Tutor** (conversation `mode: "tutor"`): the AI guides Socratically and never gives the final answer unless `intent` is `reveal`.
    - `intent` only works in tutor conversations with message `mode: "normal"` (400 otherwise) and after at least one user message. `content` may be empty; stored user message is "Minta petunjuk" / "Tunjukkan jawaban" (or the content if given).
    - `hint` gives the next smallest step and raises `hint_level` by 1, max 2. A third `hint` returns 400. Show "Minta petunjuk (1/2)" at 0, "(2/2)" at 1, "Tunjukkan jawaban" at 2.
    - `reveal` gives the full worked answer and resets `hint_level` to 0. A typed message (no intent) also resets it to 0, so each new attempt gets a fresh hint budget.
    - Only typed questions earn chat XP; `hint`, `reveal`, `simpler` and `example` return a zero-XP `reward`.
- `DELETE /chats/{id}` returns `204`.

## Quiz

```json
Question = { "index": 0, "question": "...", "options": ["A", "B", "C", "D"], "answer_index": 2, "explanation": "...", "concept": "Normalisasi 2NF" | null }
Quiz = { "id": "uuid", "topic_id": "pemrograman", "difficulty": "easy" | "medium" | "hard", "question_count": 10, "questions": Question[], "created_at": "..." }
```
`concept` (max 60 chars) is the concept the question tests; `null` on quizzes created before this field existed.

- `POST /quizzes` `{ "topic_id": "...", "difficulty": "medium", "count": 5 | 10 | 15, "focus": "optional subtopic, max 100 chars", "source": Source | null }` returns `Quiz`. Generated by Groq with strict `json_schema` structured output; exactly 4 options and exactly one correct answer, validated server-side. The answer key is included so the app can give instant Duolingo-style feedback per question.
  - `source` (optional) grounds every question in the given material. Exactly one of:
    ```json
    { "type": "pdf", "id": "<source id from POST /sources/pdf>", "page_from": 1, "page_to": 12, "concepts": ["2NF"] }
    { "type": "text", "text": "extracted photo text, 1..4000 chars" }
    { "type": "lecture", "id": "<lecture id>" }
    ```
    `pdf`: pages are 1-based and inclusive (`page_from <= page_to`, max 60); `concepts` is optional (max 8, each max 60 chars) and puts pages mentioning them first. 404 if the PDF source is not yours or has expired (24 h), 422 if `page_to` is past the last page or the chosen pages have no text. `lecture`: 404 if not yours. Long material is sampled down to fit one Groq request.
- `POST /quizzes/{id}/explain` `{ "question_index": 3, "chosen_index": 1 }` returns `{ "why_wrong": "...", "why_right": "...", "tip": "..." }` (each plain text, max 400 chars, Indonesian). Works before submit. `question_index` 0..14 and inside the quiz (422), `chosen_index` 0..3 and not the correct answer (400). Also adds the question to the user's review cards (idempotent, due tomorrow). 404 if the quiz is not yours.
- `POST /quizzes/{id}/submit` `{ "answers": [2, 0, 1, ...] }` (one entry per question, `-1` for skipped). The server grades with its stored key (never trusts a client score). One submission per quiz (409 on repeat). Every wrong or skipped answer becomes a review card due tomorrow. On a streak repair day the submit counts toward the repair. Returns:
```json
{ "attempt": QuizAttempt, "reward": Reward }
QuizAttempt = { "id": "uuid", "quiz_id": "uuid", "topic_id": "...", "difficulty": "medium", "correct": 8, "total": 10, "score": 80, "created_at": "..." }
```
- `GET /quizzes/attempts` returns `QuizAttempt[]`, newest first.
- `GET /quizzes/attempts/{id}` returns `{ "attempt": QuizAttempt, "quiz": Quiz, "answers": [int] }` for reviewing.

## Ulang berkala (spaced repetition)

```json
ReviewCard = {
  "id": "uuid",
  "topic_id": "basis-data",
  "concept": "Normalisasi 2NF" | null,
  "source": "quiz" | "lecture",
  "front": "question or prompt",
  "back": "answer (quiz cards: correct option, blank line, explanation)",
  "options": ["A", "B", "C", "D"] | null,   // quiz cards keep their options
  "answer_index": 2 | null,
  "interval_days": 0,
  "reps": 0,
  "due_date": "2026-11-21",
  "preview": { "again": 1, "hard": 2, "good": 4, "easy": 8 }   // interval in days each grade would give
}
```

- `GET /review/summary` returns:
```json
{ "due_today": 7, "total": 25, "forecast": [ { "date": "2026-11-21", "count": 7 }, ... 7 items starting today ], "topics": [ { "topic_id": "basis-data", "due": 3, "total": 12 } ] }
```
  `due_today` and the first forecast item include overdue cards. `topics` lists only topics with cards.
- `GET /review/due?limit=20` (1..100) returns `ReviewCard[]` due today or earlier, oldest due first.
- `POST /review/cards/{id}/grade` `{ "grade": "again" | "hard" | "good" | "easy" }` returns `{ "card": ReviewCard, "next_due": "2026-11-25", "interval_days": 4, "reward": Reward }`. Awards 2 XP (counts for streak and quests). `409` `"Kartu ini belum jatuh tempo."` if the card is not due yet. 404 if not yours.
- `POST /review/cards` `{ "source": "lecture", "source_ref": "<lecture id>" }` saves that lecture's 5 flashcards as cards due today. Returns `{ "added": 5 }` (0 when already saved). 404 if the lecture is not yours.

Scheduling (simplified SM-2, ease starts at 2.5):
- First review: again 1, hard 2, good 4, easy 8 days.
- Later reviews from the current interval `i`: again 1 day (ease -0.2, a lapse); hard `max(2, round(i * 1.2))` (ease -0.15); good `max(4, round(i * ease))`; easy `max(8, round(i * ease * 1.3))` (ease +0.15). Ease never goes below 1.3, intervals cap at 365 days.
- If the card's topic has an upcoming exam, the interval is capped at `max(1, days_until_exam // 2)` so the card comes up again before the exam. `preview` already includes this cap.

## Foto Soal

`POST /vision/extract` (`multipart/form-data`):

| Field | Value |
|-------|-------|
| `image` | file, JPEG, PNG or WebP, max 4 MB (downscale to 1600 px long edge on the device) |
| `topic_id` | topic the user is in, used as the fallback topic |

Returns `{ "text": "...", "topic_id": "basis-data", "subject": "Normalisasi" }`. `text` is the question as read from the photo (max 4000 chars, line breaks kept); `topic_id` is the detected topic; `subject` is a short subtopic (max 60 chars). The image is only held in memory for the request, never stored. `415` wrong type, `413` too large, `422` `"Tidak ada teks soal yang terbaca..."` when no question text is found.

Next steps in the app: tutor chat via `POST /chats` with `mode: "tutor"` and `seed: text`, or a quiz via `POST /quizzes` with `source: {"type": "text", "text": text}` and `count: 5`.

## Kuis dari Catatan (PDF)

`POST /sources/pdf` (`multipart/form-data`):

| Field | Value |
|-------|-------|
| `file` | PDF, max 10 MB, max 60 pages, not password protected |
| `topic_id` | topic |

Returns:
```json
{ "id": "uuid", "filename": "Bab 3 Normalisasi.pdf", "pages": 12, "concepts": ["1NF", "2NF", "3NF"], "expires_at": "2026-11-22T05:00:00Z" }
```
Only the extracted text per page is kept, for 24 hours (`expires_at`), then deleted. The PDF itself is never stored. `concepts` has 1..8 items. `415` not a PDF, `413` too large, `422` with a specific message for: more than 60 pages, password protected, damaged file, or no extractable text (scanned PDF).

Use the `id` as `source: {"type": "pdf", ...}` in `POST /quizzes`.

## Rekam Kuliah

```json
Lecture = {
  "id": "uuid",
  "topic_id": "basis-data",
  "title": "Transaksi dan ACID",
  "duration_sec": 2700,
  "summary": [ { "term": "Atomicity", "desc": "..." } ],     // 3..6 items
  "key_terms": ["ACID", "Commit"],                            // up to 10
  "marked": [ { "at_sec": 1120, "text": "..." } ],            // one per bookmark, ascending
  "flashcards": 5,                                            // number of flashcards
  "saved_to_review": false,                                   // flashcards already saved via POST /review/cards
  "created_at": "..."
}
LectureDetail = Lecture + { "transcript": "full transcript text", "flashcard_items": [ { "front": "...", "back": "...", "concept": "ACID" | null } ] }
```

- `POST /lectures` (`multipart/form-data`) returns `Lecture`:

| Field | Value |
|-------|-------|
| `audio` | M4A (AAC in MPEG-4), max 25 MB |
| `topic_id` | topic |
| `duration_sec` | integer 1..5400 |
| `marks` | JSON array of whole seconds, e.g. `[95, 1120]`, max 100, optional (default `[]`). Marks past the duration are dropped |

  Pipeline: Whisper (`whisper-large-v3-turbo`, Indonesian, segment timestamps), then a structured summary. The audio is only held in memory and dropped right after transcription. `duration_sec` in the response is the duration Groq measured (the sent value if Groq omits it). Can take up to a few minutes for a 90 minute recording. `415` not M4A, `413` too large, `422` no recognizable speech or bad `marks`/`duration_sec`.
- `GET /lectures?topic_id=<optional>&limit=50&offset=0` returns `Lecture[]`, newest first.
- `GET /lectures/{id}` returns `LectureDetail`.
- `DELETE /lectures/{id}` returns `204`. Review cards already saved from it are kept.

Next steps in the app: "Buat 10 soal" via `POST /quizzes` with `source: {"type": "lecture", "id": id}` and `count: 10`; "Simpan ke Ulang" via `POST /review/cards`.

## Mode Ujian

```json
Exam = {
  "id": "uuid",
  "topic_id": "basis-data",
  "title": "UTS Basis Data",
  "exam_date": "2026-12-01",
  "days_left": 10,
  "intensity": "santai" | "normal" | "ngebut",
  "mastery": 64,                                                    // 0..100
  "concepts": [ { "concept": "Normalisasi", "mastery": 90, "status": "ok" | "focus" | "new" } ],
  "projected": { "santai": 78, "normal": 90, "ngebut": 97 },
  "plan_today": { "cards": 14, "minutes": 20, "quiz_concept": "Indexing" | null }
}
```

- `GET /exams` returns `Exam[]` for exams today or later, soonest first.
- `POST /exams` `{ "topic_id": "...", "title": "max 60 chars", "exam_date": "YYYY-MM-DD", "intensity": "normal" }` returns `Exam`. `intensity` defaults to `normal`. `exam_date` must be today..today + 365 (422). One upcoming exam per topic (409).
- `PATCH /exams/{id}` with any subset of `title, exam_date, intensity` returns `Exam`.
- `DELETE /exams/{id}` returns `204`.

How the numbers are computed (label `projected` as an estimate in the UI):
- Mastery per concept: correct ratio of the user's answers to questions with that concept in the topic over the last 30 days, recent answers weighted higher (10 day half life), blended 70/30 with review-card retention from each reviewed card's last grade. `mastery` is the same over all answers in the topic, 0 with no data.
- `status`: `focus` below 50, `ok` 50 and up, `new` when the concept appeared (in a recent quiz, an unexpired PDF, or an unreviewed saved card) but has no answers or grades yet (`mastery` 0). Sorted focus, new, ok, then by mastery; max 12.
- `projected[k] = min(99, mastery + (100 - mastery) * f * min(1, days_left / 14))` with f = 0.35 / 0.6 / 0.85, never below `mastery`.
- `plan_today.cards`: the topic's cards due by the exam spread over the days left (x0.8 santai, x1.3 ngebut), at least the cards due today. `minutes = round(cards * 0.75 + 5 * quizzes)` with 1 quiz a day (2 for ngebut). `quiz_concept` is the weakest concept to quiz on.

## Email (Gmail SMTP) and phone notifications

Sent from the backend; nothing on the device.
- **Verification code** on `/auth/start`.
- **Streak reminder**: a scheduler checks every 15 min; when a user's local hour equals `reminder_hour`, they have not earned XP today, and `notify_streak` is on, send once per day. Copy varies with streak length (0 = gentle nudge, >0 = "jangan putus streak X hari") and mentions how many review cards are due when there are any.
- **Streak repair**: instead of the streak reminder on a day with an open repair offer: "Streak 14 harimu bisa dipulihkan hari ini", with a button to `sipintar://streak-repair`. Once per day, respects `notify_streak`.
- **Vacation ending**: the day before the last vacation day, at the reminder hour: "Besok hari terakhir Mode Libur". Respects `notify_streak`. Streak, quiz result and weekly emails are not sent during a vacation.
- **Quiz result**: after submit, if `notify_quiz_result`, a summary with score, wrong questions and their explanations.
- **Weekly recap**: Sunday at `reminder_hour` local, if `notify_weekly`: XP this week, streak, quizzes, leaderboard rank.
- Every email except the code has a one-click unsubscribe link: `GET /email/unsubscribe?token=<signed>` (HMAC, encodes user id + category) that flips the matching `notify_*` flag and returns a small HTML confirmation page. Repair and vacation emails unsubscribe from the streak category.
- All sends are logged (`email_log`) for idempotency.

### Phone notifications
No push service. The app schedules a WorkManager job for the next local `reminder_hour`, calls `GET /me/notifications`, shows each item it has not shown before (by `key`), and schedules the next day. Every reminder therefore arrives by email and as a notification, controlled by the same `notify_*` flags.

- `GET /me/notifications` → `{"items": [{"key", "kind", "title", "body", "deep_link"}]}`. Kinds: `streak`, `streak_repair` (deep link `sipintar://streak-repair`), `vacation_end`, `weekly`, `rank_drop`. Same rules as the emails above, evaluated for the user's local today without the hour check. Never sends email. Keys equal the email idempotency keys, e.g. `streak:<user_id>:2026-11-18`.
- Quiz results are posted by the app right after submit when `notify_quiz_result` is on; no endpoint.

## Health

`GET /health` returns `{"status": "ok"}`.
