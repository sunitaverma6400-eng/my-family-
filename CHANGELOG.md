# Changelog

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

## M19A Evolution Upgrade — relay additions

- Added authenticated worker mesh registry: heartbeat, status, leave, stale-node reporting, and optional Redis-backed shared state via `REDIS_URL`.
- Added review-first log analysis for timeout, quota/rate-limit, authentication, server-error, and memory failure patterns.
- Added `/evolution/status` to make the safety boundary explicit: no automatic code edits or deployment.
- Updated relay feature contract and API documentation. Existing endpoints and Android API version remain unchanged.
- Validation in this workspace: Python syntax checks and mesh/evolution smoke tests pass. Full relay test suite and Android APK build still need CI validation.


## M20A
- Operations dashboard endpoints: `/ops/metrics`, `/ops/diagnostics`, `/ready`.
- Request IDs (`X-Request-ID`) and baseline security/cache headers.
- Bounded, privacy-preserving route telemetry; request content and credentials are never recorded.
- Relay reports version `m20a`.


## M21A — Advanced Intelligence Platform
- Added bounded multi-agent collaboration planning endpoint (`/agents/collaborate`).
- Added persistent SQLite task/reminder records (`/scheduler/tasks`); tasks are records, not autonomous commands.
- Added declarative skill catalog (`/skills/catalog`) with arbitrary code execution disabled.
- Added revisioned device-state sync (`/sync/state`) with conflict detection and 64 KB payload limit.
- Added Android RelayClient methods for collaboration planning, task creation, and state upload.
- Updated Android version to 1.11.0 (versionCode 23) and relay contract to m21a.
- Safety: generated patches, skill execution, and automatic production deployment remain disabled; user approval is required.
