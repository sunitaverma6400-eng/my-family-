# Changelog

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
