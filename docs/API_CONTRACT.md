# Stark Family — app ↔ relay contract (API v1, relay m20a)

## Headers the app sends on every request (RelayClient interceptor)
| Header | Example | Meaning |
|---|---|---|
| `X-App-Token` | secret | auth (unchanged) |
| `X-App-Version` | `1.8.0` | app versionName |
| `X-App-Version-Code` | `20` | app versionCode |
| `X-Api-Version` | `1` | contract version the app speaks |

Old apps send none of the last three: the relay answers normally and reports `compat.status = "unknown"`.
The relay **never refuses** a request because of a version mismatch; it only reports it.

## Compatibility verdict (`compat.status`)
`ok` · `unknown` (app did not identify itself) · `app_too_old` (code < `min_app_version_code`) · `app_newer` (app wants a higher API than the relay has: redeploy Render).

## New endpoints (M17)
| Method + path | Auth | Purpose |
|---|---|---|
| `GET /version` | open | `relay_version`, `api_version`, `min_app_version_code`, `features[]`, `compat` |
| `GET /health` | open | as before + `api_version`; `app_compat` only when the app identified itself |
| `GET /brain_status` | token | as before + `relay{}` and `app_compat{}` (shown at the top of 🧠 Brain Status) |
| `GET /tools/registry` | token | every tool: `level`, `approval`, `timeout_s`, `rate_per_min`, `risk`; plus per-character permissions |
| `GET /audit?n=100` | token | last tool decisions (proposed / dropped / rate_limited / orchestrate runs). **Never contains arguments.** |
| `POST /orchestrate/plan` | token | `{goal, memory[]}` → `{steps[], via: model\|fallback, notes[]}`. Runs nothing. |
| `POST /orchestrate/run` | token | `{goal, memory[], run_id?}` → plan + bounded execution (see limits) |
| `POST /orchestrate/cancel` | token | `{run_id}` stops after the current step |
| `POST /orchestrate/stop_all` | token | Emergency Stop: cancels all runs, blocks new runs |
| `POST /orchestrate/resume` | token | lifts the Stop |

## Changed responses
* `/chat` and `/chat/stream` `tool_calls[]` entries gain `level` (`auto`/`confirm`), `approval` (`always`/`by_autonomy`), `timeout_s`. Extra fields are ignored by older apps. Calls over a tool's per-minute ceiling are dropped with note `dropped:<tool>:rate_limited`.
* `/summarize` (daily) `facts[]` entries gain `explicit` (bool) and `confidence` (0–100). Defaults when the model omits them: `true`, `70`.

## Orchestrator limits (enforced in code)
≤ 5 steps · ≤ 8 model calls · ≤ 50 s · identical (agent, task) dropped · same answer twice in a row ends the run (`loop_stopped`) · one retry only for an empty reply · steps that send / delete / share / buy / call / change settings are **never executed on the relay**: they return `needs_approval` · ULTRON is observer-only (a change step given to him is `held`).
Run states: `done` · `degraded` · `cancelled` · `stopped`. Step statuses: `ok` · `empty` · `busy` · `needs_approval` · `loop_stopped` · `skipped`.

## Versioning rule
Adding optional fields = same API version. Removing/renaming a field or changing its meaning = bump `API_VERSION` in `relay/contract.py` **and** `X-Api-Version` in `RelayClient.kt`, and raise `MIN_APP_VERSION_CODE` only if old apps would break.

## M19 additions (same API version: only optional additions)
* `/rule_from_text` may now return triggers `charging_start`, `charging_stop`, `network_change` (`to`: `wifi|mobile|none`). An app older than 1.10.0 does not know them and will show the rule as "?" and never fire it, so update the app before teaching such rules.
* `/orchestrate/run` is idempotent per `run_id`: repeating a finished id returns the saved result with `replayed: true` and makes no model calls; repeating a running id returns `state: "running"` and does not start a second run. Ids are remembered for the last 64 runs while the relay stays up.

## M20 additions (same API version)
| Method + path | Auth | Purpose |
|---|---|---|
| `GET /security/status` | token | `token_slot` (`current`/`next`), `rotation_in_progress`, `hint`, `unauthorized_last_15min`, `uptime_s` |
| `GET /metrics` | token | uptime, request/5xx/401 counts, p50/p95 latency (overall + per route), last 15 min, `next_token_uses`, `providers` |

Token rotation: env `APP_TOKEN_NEXT` (optional, added by hand on Render) is accepted in addition to `APP_TOKEN`. Metrics record route, status and duration only.
