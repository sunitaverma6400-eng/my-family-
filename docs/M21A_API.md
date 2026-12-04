# Stark Family M21A API

All endpoints below require the existing `X-App-Token` header.

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/agents/collaborate` | Create a bounded multi-agent plan; no agents are launched |
| GET | `/skills/catalog` | Read-only declarative skill registry |
| GET | `/scheduler/tasks` | List saved tasks/reminders |
| POST | `/scheduler/tasks` | Create a task record |
| PATCH | `/scheduler/tasks/{id}` | Change task status |
| GET | `/sync/state?device_id=...` | Read device state and revision |
| PUT / POST | `/sync/state` | Save state with optimistic revision check (POST alias for Android client) |

## Safety and limits

- Collaboration planning returns at most four proposed roles and never starts background workers.
- Task scheduler stores task records only. It does not run shell commands or external actions.
- Skills are metadata/permission declarations, not executable downloaded code.
- Device sync accepts JSON objects up to 64 KiB and requires a safe 3–80 character device ID.
- Sync writes use `expected_revision`; stale writes return HTTP 409 instead of silently overwriting newer state.
- Code generation, self-modification, and automatic production deployment remain disabled. Human review and tests are required.

## Storage

SQLite database path is controlled by `M21_DB_PATH`, defaulting to `relay/m21_state.sqlite3`. Configure a persistent mounted disk path on hosting if task and sync data must survive redeploys. Do not commit the database file or secrets to Git.
