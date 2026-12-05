# Changelog

## M21a — Offline fallback, no AI needed (app 1.12.0 / code 24; relay unchanged at m20a)

### Implemented, NOT compiled or run here (no Android SDK): needs the GitHub Actions build + a phone
- **`OfflineIntent.kt`:** if the relay cannot be reached (no internet, Render asleep or down, or the model stays busy), a few plain device commands still work **on the phone itself, with no AI**: timer, alarm, torch on/off, do-not-disturb on/off, open an app. Hindi, Devanagari digits, Hinglish and English phrasing ("5 मिनट का टाइमर", "सुबह 6:30 का अलार्म", "10 मिनट बाद जगा दो" → a timer, "टॉर्च बंद करो", "यूट्यूब खोलो").
- Same safety as always: the existing confirm dialog and kill switch apply; an alarm hour that could be morning or evening ("कल 6 बजे") is **never guessed**, it asks first; unrecognised or unclear text is **not** acted on and is kept as 📮 unsent. Chat shows "📴 Relay नहीं मिला, पर यह सीधे फ़ोन पर हो सकता है (बिना AI)".
- The parsing rules were checked with a Python port on 30 phrases (29 behaved as intended; the one miss was a mistyped test phrase, not a rule bug). The Kotlin itself is unverified.

### NOT in M21a
- **Still no on-device language model.** Offline = these few commands only; free-form chat still needs the relay. See the note below on how to decide.
- Only the failure path uses it: when the relay works, everything goes through the AI as before.

### On-device model: what is known (checked in Google's docs, Dec 2026)
- MediaPipe's LLM Inference API is "maintenance-only"; Google points new work to **LiteRT-LM** (Kotlin API, listed stable). Gemma 3 1B (int4) is about 0.5 GB and Google suggests at least 4 GB RAM; its published phone numbers are for flagship phones (Galaxy S24 Ultra class), **none for a Snapdragon 695**, so speed and Hindi quality on a vivo T2 5G must be tested, not assumed.
- Cheapest test before any code: install Google's "AI Edge Gallery" app, download Gemma 3 1B, ask it 5 Hindi questions and some timer/alarm requests. If the speed and Hindi are acceptable, integration (LiteRT-LM, off by default, "📱 फ़ोन पर चला" label, cloud never used silently) is worth building; if not, this M21a fallback is the right ceiling for this phone.

### Check on the phone
1. Turn on airplane mode, then in chat type "5 मिनट का टाइमर": a "📴" note, then the clock app gets a 5-minute timer.
2. "कल 6 बजे का अलार्म": the phone asks to confirm 06:00 (it does not guess). "सुबह 6 बजे का अलार्म": no question.
3. "टॉर्च जलाओ" / "टॉर्च बंद करो"; "यूट्यूब खोलो".
4. "मौसम कैसा है": nothing is run; the message appears under 📮 अधूरा संदेश in 🎛 कमांड.
5. ⛔ kill switch on, then "टॉर्च जलाओ" offline: nothing happens.

## M20a — Ultimate Evolution, first slice (app 1.11.0 / code 23, relay m20a)

### Implemented AND tested here (relay: 311 unit tests pass, 52 of them for M17–M20)
- **Token rotation without downtime:** set `APP_TOKEN_NEXT` on Render (add it by hand under Environment; it is deliberately not in render.yaml so a blueprint sync cannot prompt or break). The relay then accepts both. `GET /security/status` says which token the app used and what to do next, and never shows a secret. Comparison is constant-time for both tokens. "Revoke access" = change `APP_TOKEN` (there are no per-device sessions in this design).
- **Metrics without content:** `GET /metrics` (token) gives uptime, request counts, 5xx and 401 counts, p50/p95 latency (overall and per route), the last 15 minutes, next-token uses, provider health. Only route, status code and duration are recorded: no headers, bodies, tokens or text.

### Implemented, NOT compiled or run here (no Android SDK): needs the GitHub Actions build + a phone
- **🛡 Security Center** (`SecurityCenter.kt`, chip "🛡 सुरक्षा" in 🎛 कमांड): permission dashboard (mic, camera, location incl. "always", notifications, accessibility, overlay, notification access, contacts, calendar, SMS, all-files) with what each is for, ✓/✗ and a button to the right Android settings page; **⛔ Emergency Stop** (kill switch + plans + voice + camera wait); token/rotation status and unauthorized-attempt count; diagnostics (app/relay version match, uptime, requests, 5xx, latency, last 15 min); the relay's recent tool decisions (time, tool, status only); shortcut to the encrypted memory backup.
- **Crash log** (`CrashLog.kt`): a crash writes time, error type, a short message and the first stack lines to a file on the phone, shown in the Security Center. Never sent anywhere.
- **Unsent-message keeper:** when a message gets no answer (relay down, model busy), it is saved and shown in 🎛 कमांड as "📮 अधूरा संदेश" with 🔁 फिर भेजो. Cleared by the next good answer.
- **Mode indicator:** the strip says "☁ क्लाउड (आपका relay)" or "📴 ऑफ़लाइन: जवाब नहीं आएँगे, संदेश सुरक्षित".
- **Voice:** 🔁 दोहराओ (replays the last spoken reply) and ⏹ now also stops speech. Already in M16 and unchanged: interrupt, voice picker per character, speed, device/cloud voice, text chat as fallback, visible 🎤 state, wake word only if you turn it on.
- **Release signing path:** `build.gradle.kts` signs `release` only if CI provides the key variables; new workflow `release-apk.yml` (manual or `v*` tag) decodes the key from GitHub secrets into a temp file, builds, **verifies the certificate is not the debug one**, and deletes the key. Debug builds are untouched. Read `docs/RELEASE.md` first: installing a release APK over the debug install means uninstalling it, which erases app data.

### NOT in M20a (honest list)
- **No on-device (local) AI model.** Adding one needs a new native dependency (e.g. MediaPipe LLM or llama.cpp) plus a model download of roughly 1–3 GB, and only works well on phones with plenty of RAM. I cannot add or verify that here; without it, "offline" means "no answers, nothing lost". If you want it, say so and give the phone's RAM.
- No server-side job queue (nothing in the app needs the cloud to run work later).
- Relay metrics and the audit log reset when Render restarts the relay; there is no persistent monitoring or alerting.
- No automatic secret scanning or dependency review; no R8/minification; no Play Store signing.
- Rules still cannot hear "charger plugged" instantly (15-minute check, from M19).

### Check on the phone
1. 🎛 कमांड > 🛡 सुरक्षा opens. Permission rows show ✓/✗; tap "खोलो" on a ✗ and return, then 🔄.
2. Diagnostics: app 1.11.0, relay m20a, "मेल ✓", uptime/requests/latency filled in.
3. Turn Wi-Fi/data off, send a chat message: error note says the message is safe; 🎛 shows 📮 with the text; turn network on, 🔁 फिर भेजो sends it.
4. Speak/read a reply, then 🎛 > 🔁 दोहराओ plays it again; ⏹ stops it.
5. ⛔ अभी सब रोको: strip shows kill switch on; ▶ फिर चालू करो restores.
6. Token rotation dry run (optional): add APP_TOKEN_NEXT=<new> on Render, put the new token in the app, 🔄 in Security Center: "ऐप नए token पर है…". Then set APP_TOKEN to the new value and remove APP_TOKEN_NEXT.

## M19a — Autonomous Evolution (app 1.10.0 / code 22, relay m19a)

### Implemented AND tested here (relay: 298 unit tests pass, 39 of them for M17–M19)
- Rule triggers `charging_start`, `charging_stop`, `network_change` (to wifi/mobile/none): validated on the relay, taught by voice/text like any rule, prompt tells the model to say the check delay honestly.
- Orchestrator idempotency: the same `run_id` never runs twice (finished = saved answer replayed, running = refused).

### Implemented, NOT compiled or run here (no Android SDK): needs the GitHub Actions build + a phone
- The three new triggers on the phone. Android has no always-on, battery-cheap way to hear "charger plugged" or "Wi-Fi joined" for a background app, so the existing 15-minute WorkManager job compares with last time: **a rule can fire up to ~15 minutes late**, and the rule text says so. Nothing runs in the background all the time.
- Per-rule **pause** (1 hour / 1 day, automatic resume; logged as "skipped: paused"), kept separate from ⏻ disable.
- Per-rule **🧪 परखो**: shows whether conditions hold right now and what level would happen, running and logging nothing.
- Every rule card now shows its **risk** (from its actions, in code), the **permissions it needs**, and its **last result**.
- **Background health line** in 🧭 > setup: when the 15-minute check last ran, with a warning if it is older than 45 minutes (battery saver / vendor restrictions), plus a plain note that Android gives no guarantee.
- Already in M16 and unchanged: rules start at L1 (suggest only), calls/messages can never be automatic, kill switch, "why did this run" log, edit by re-teaching, delete, battery-optimization and permission shortcuts, Doze-friendly design (WorkManager + inexact alarms, no foreground service).

### Not done in M19a (honest list)
- No foreground service was added: nothing in M19 needs a user-visible ongoing task, so adding one would only cost battery.
- The relay has no job queue (nothing genuinely needs the cloud to run later); only the idempotency and the existing retry/budget ceilings.
- No "selected app state" trigger beyond the existing "app opened"; no calendar trigger.
- Pause timestamps live in app preferences, not in the rule database, on purpose (no new database migration on top of M17's).
- Smart-home integrations: none (no supported API was in scope; the existing Wi-Fi/Bluetooth actions only open the system panel).

### Check on the phone
1. 🧭 > नियम: teach "जब मैं चार्जर लगाऊँ तो DND बंद कर दो" → draft says "जाँच हर ~15 मिनट में". Save.
2. Card shows जोखिम / ज़रूरी अनुमतियाँ (DND अनुमति) / (no "आख़िरी" yet).
3. 🧪 परखो → a sentence, and "❓ क्यों चला" still shows nothing new.
4. ⏸ 1 घंटा → red "पॉज़ है … तक"; ▶ पॉज़ हटाओ clears it.
5. Plug the charger, wait up to ~15–20 min (or open the app so the worker runs): the log shows `ran`/`skipped` with the reason.
6. Setup panel: "बैकग्राउंड जाँच … मिनट पहले चली ✓".

## M18a — Visual Evolution (app 1.9.0 / code 21; relay unchanged at m17a)

### Implemented, NOT compiled or run here (no Android SDK in this environment): needs the GitHub Actions build + a phone
- **🎛 Command Center** (`CommandCenter.kt`, button "🎛 कमांड" on the chat header). Plain 2D Compose; the M15 holograms/3D keep their own low-power fallback and are not touched.
  - Always-visible status strip: 🎤 listening, 📷 camera open / picture being sent, relay up (version + ms), kill switch.
  - Centre ring with the character's state (ready / listening / looking / thinking / stopped); static when "गति कम" is on.
  - Panels, each opens something real: agents (tap = talk to that one), 📚 याददाश्त (opens Memory; shows conflict count), 📋 गतिविधि (opens Activity), 🩺 सिस्टम (battery, network, relay time + version match; tap = full Brain Status), ⚙ running tasks, ✋ approvals waiting.
  - Bottom bar, always reachable: 🎤 push-to-talk (fills the task box), ⏹ Stop (stops plans on the relay + stops waiting for the camera), ▶ resume, 🔇/🔊 mute this character, 🆕 clear this chat, ⛔ kill switch.
- **Orchestrator on the phone** (`Orchestra.kt` + `RelayClient`): give Jarvis a big goal; the relay plans (≤5 steps, ≤8 calls, ≤50 s) and the screen shows every step, who did it and the combined answer. Steps that would send/delete/share/buy/call are never run: they show as ✋ and "✅ चैट में करवाओ" hands them to the normal chat, where the phone's own "करूँ?" dialog and kill switch still apply. Per-plan ⏹ and a global Emergency Stop (new plans refused until ▶).
- **Camera consent and visibility** (`Camera.kt`, `MoreTools.kt`): the confirm dialog now says exactly where the picture goes (your relay → cloud vision model, not read on the phone) and that it is deleted afterwards; "camera open" / "sending" indicator; Stop drops the picture before anything is sent; the answer shows the model's confidence and a warning under 60%, plus which model read it.
- Relay ping falls back to `/health` for relays older than m17a.

### Not done in M18a (honest list)
- No 3D avatar inside the dashboard (the ring is 2D on purpose; M15 3D stays in chat/room).
- Stop cannot close the system camera app once it is open; it makes the app stop waiting and discard the picture.
- The relay's `/orchestrate/plan` preview is not used by the phone yet (plans run directly).
- Run history lives in memory only: closing the app clears the task list.
- No automated Android tests; nothing here has been compiled.

### Check on the phone
1. Chat header → 🎛 कमांड: status strip, ring, panels appear; 🔄 refreshes relay/battery/network.
2. Tap 📚 / 📋 / 🩺 panels and the agent chips: each opens its screen or switches character.
3. Type a goal ("मौसम देखो और छाता ले जाने की सलाह दो") → ▶ चलाओ: steps fill in with names and a final answer.
4. Goal with a send step ("Mummy को संदेश भेजो कि मैं देर से आऊँगा"): a ✋ line appears and nothing is sent; "✅ चैट में करवाओ" opens chat and the phone asks first.
5. ⏹ during a plan, then ▶; ⛔ then check that ▶ चलाओ refuses.
6. 📷 देखो: consent text names the relay and cloud model; the strip shows 📷; ⏹ before taking the picture → nothing is sent.

## M17a — Intelligence Evolution (app 1.8.0 / code 20, relay m17a, API v1)

### Implemented AND tested here (relay: 292 unit tests pass, 33 of them new)
- Relay version fixed: `VERSION` was still `m13a`; now `m17a`, single source in `relay/contract.py`; the old test that hard-coded `m13a` now reads the constant.
- App↔relay contract: `/version`, compat verdict, headers, API doc (`docs/API_CONTRACT.md`).
- Tool policy: level / approval / timeout / per-minute rate limit for all 40 tools, audit log without argument content, `/tools/registry`, `/audit`.
- Orchestrator: planner (model, with talent-registry fallback), bounded runner, loop detection, approval holds, cancel, global Stop/Resume, budget limits.
- Summarizer returns `explicit` + `confidence` per fact.

### Implemented, NOT compiled or run here (no Android SDK in this environment): needs the GitHub Actions build + a phone
- Memory 2.0 on the phone (`Memory.kt`, `MemoryScreen.kt`): Room v1→v2 migration (new columns `origin`, `confidence`, `project`, `conflictWith`); stated vs inferred; repeats never downgrade; narrow contradiction check (flipped "not" or changed number) → both facts flagged and kept out of the AI's context until you press "✅ यह वाली सही है"; inferred facts reach the AI labelled as guesses; `#tag` at the start of a new note groups it into a project (search by tag works); backup/restore carries the new fields (old backups still restore; conflict flags are not carried over).
- App sends version headers (`RelayClient.kt`, `BuildConfig`); 🧠 Brain Status shows relay version and any mismatch.
- `contradicts()` logic was checked with a Python port on 9 sentence pairs (all behave as intended after one fix); the Kotlin itself is unverified.

### Already in M16 (not rebuilt): hybrid keyword+embedding retrieval, memory view/edit/delete/export, AES-GCM encrypted backup, model router with key pools/cooldown/circuit breaker/fallback tiers (text, vision, speech), kill switch.

### Pending (by design, later milestones)
- Phone UI for the orchestrator (Active Tasks panel, approvals, Stop button) → M18 Command Center. The endpoints exist and are tested; nothing in the app calls them yet.
- Vector search over *episodes/notes* with source-quality ranking beyond what M16 has.
- M18 (Command Center, camera consent flow), M19 (automation hardening), M20 (hybrid local AI, security center, release signing).

### Known limitations
- Contradiction detection is deliberately narrow; "my name is A" vs "my name is B" is not caught.
- Orchestrator runs are synchronous (≤50 s); on Render free tier a cold start can eat part of that.
- Rate limiter and audit log live in relay memory: they reset when Render restarts the relay.
- Debug keystore is still committed on purpose (installable CI builds). Release signing is M20.

### Do before installing 1.8.0
1. In 📚 याददाश्त make an encrypted backup (migration is written to keep data, but this is a DB schema change that was not run on a phone).
2. Push, wait for the green Actions build, install over the old app.
3. Check: Memory opens and old facts are there; 🧠 Brain Status shows `RELAY m17a · API v1 · app 1.8.0`.
