"""M21A platform services: bounded multi-agent planning, task scheduling, skills and sync.

This module stores user-provided task/state data only. It never executes arbitrary
skills, shell commands, generated code, or autonomous deployments.
"""
from __future__ import annotations
import json, os, re, sqlite3, threading, time, uuid
from pathlib import Path

_SKILLS = [
    {"id":"research_brief", "name":"Research Brief", "category":"research", "approval":"user_request", "execution":"not_enabled"},
    {"id":"memory_recall", "name":"Memory Recall", "category":"memory", "approval":"user_request", "execution":"relay_endpoint_only"},
    {"id":"task_breakdown", "name":"Task Breakdown", "category":"planning", "approval":"user_request", "execution":"planning_only"},
    {"id":"system_diagnostics", "name":"System Diagnostics", "category":"operations", "approval":"authenticated_admin", "execution":"read_only"},
    {"id":"code_review", "name":"Code Review Proposal", "category":"development", "approval":"human_review", "execution":"proposal_only"},
]
_ROLE_RULES = [
    ("jarvis", ("plan", "coordinate", "break", "schedule", "organize")),
    ("vision", ("image", "camera", "visual", "diagram", "design")),
    ("friday", ("code", "debug", "software", "api", "build")),
    ("edith", ("research", "source", "compare", "facts", "study")),
    ("ultron", ("system", "architecture", "mesh", "diagnostic", "optimize")),
]

class M21Store:
    def __init__(self, path=None, clock=time.time):
        self.path = path or os.environ.get("M21_DB_PATH", str(Path(__file__).with_name("m21_state.sqlite3")))
        self.clock = clock
        self._lock = threading.RLock()
        Path(self.path).parent.mkdir(parents=True, exist_ok=True)
        with self._connect() as db:
            db.execute("CREATE TABLE IF NOT EXISTS tasks (id TEXT PRIMARY KEY, title TEXT NOT NULL, due_at INTEGER, status TEXT NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)")
            db.execute("CREATE TABLE IF NOT EXISTS sync_state (device_id TEXT PRIMARY KEY, revision INTEGER NOT NULL, payload TEXT NOT NULL, updated_at INTEGER NOT NULL)")

    def _connect(self):
        db = sqlite3.connect(self.path, timeout=5)
        db.row_factory = sqlite3.Row
        return db

    def create_task(self, title, due_at=None):
        title = str(title or "").strip()
        if not title or len(title) > 240:
            raise ValueError("title must be 1-240 characters")
        if due_at is not None:
            try: due_at = int(due_at)
            except (TypeError, ValueError): raise ValueError("due_at must be a Unix timestamp")
            if due_at < int(self.clock()) - 60 or due_at > int(self.clock()) + 366*86400:
                raise ValueError("due_at must be within the next 366 days")
        now = int(self.clock()); task_id = uuid.uuid4().hex[:20]
        with self._lock, self._connect() as db:
            db.execute("INSERT INTO tasks VALUES (?,?,?,?,?,?)", (task_id, title, due_at, "open", now, now))
        return self.get_task(task_id)

    def get_task(self, task_id):
        with self._connect() as db:
            row = db.execute("SELECT * FROM tasks WHERE id=?", (str(task_id)[:40],)).fetchone()
        return dict(row) if row else None

    def list_tasks(self, status="all", limit=100):
        limit = max(1, min(int(limit), 200))
        with self._connect() as db:
            if status in ("open", "done", "cancelled"):
                rows = db.execute("SELECT * FROM tasks WHERE status=? ORDER BY COALESCE(due_at, 9223372036854775807), created_at DESC LIMIT ?", (status, limit)).fetchall()
            else:
                rows = db.execute("SELECT * FROM tasks ORDER BY COALESCE(due_at, 9223372036854775807), created_at DESC LIMIT ?", (limit,)).fetchall()
        return [dict(r) for r in rows]

    def update_task(self, task_id, status):
        if status not in ("open", "done", "cancelled"):
            raise ValueError("status must be open, done, or cancelled")
        with self._lock, self._connect() as db:
            cur = db.execute("UPDATE tasks SET status=?, updated_at=? WHERE id=?", (status, int(self.clock()), str(task_id)[:40]))
        return self.get_task(task_id) if cur.rowcount else None

    def put_sync(self, device_id, payload, expected_revision=None):
        device_id = str(device_id or "").strip()
        if not re.fullmatch(r"[A-Za-z0-9._:-]{3,80}", device_id):
            raise ValueError("device_id must be 3-80 safe characters")
        if not isinstance(payload, dict): raise ValueError("payload must be an object")
        raw = json.dumps(payload, ensure_ascii=False, separators=(",", ":"))
        if len(raw.encode("utf-8")) > 65536: raise ValueError("sync payload exceeds 64 KB")
        now = int(self.clock())
        with self._lock, self._connect() as db:
            row = db.execute("SELECT revision FROM sync_state WHERE device_id=?", (device_id,)).fetchone()
            current = int(row[0]) if row else 0
            if expected_revision is not None and int(expected_revision) != current:
                return {"conflict": True, "revision": current}
            revision = current + 1
            db.execute("INSERT INTO sync_state(device_id,revision,payload,updated_at) VALUES(?,?,?,?) ON CONFLICT(device_id) DO UPDATE SET revision=excluded.revision,payload=excluded.payload,updated_at=excluded.updated_at", (device_id, revision, raw, now))
        return {"conflict": False, "device_id": device_id, "revision": revision, "updated_at": now}

    def get_sync(self, device_id):
        with self._connect() as db:
            row = db.execute("SELECT * FROM sync_state WHERE device_id=?", (str(device_id or "")[:80],)).fetchone()
        if not row: return {"device_id": str(device_id or "")[:80], "revision": 0, "payload": {}, "updated_at": None}
        try: payload = json.loads(row["payload"])
        except (ValueError, TypeError): payload = {}
        return {"device_id": row["device_id"], "revision": row["revision"], "payload": payload, "updated_at": row["updated_at"]}


def collaborate(goal):
    goal = str(goal or "").strip()
    if not goal or len(goal) > 2000: raise ValueError("goal must be 1-2000 characters")
    low = goal.lower()
    selected = [name for name, words in _ROLE_RULES if any(w in low for w in words)]
    if not selected: selected = ["jarvis", "friday", "edith"]
    selected = list(dict.fromkeys(selected))[:4]
    steps = []
    for idx, name in enumerate(selected, 1):
        task = {"jarvis":"Break the goal into safe, verifiable steps and coordinate the plan.",
                "vision":"Handle visual or interface requirements if present.",
                "friday":"Review technical implementation and compatibility.",
                "edith":"Identify information gaps and evidence needed.",
                "ultron":"Review architecture, reliability and operational risks."}[name]
        steps.append({"step":idx, "agent":name, "task":task, "state":"proposed"})
    return {"mode":"plan_only", "goal":goal, "agents":selected, "steps":steps,
            "requires_user_approval":True, "execution_enabled":False,
            "note":"This endpoint creates a collaboration plan; it does not launch background agents or perform external actions."}


def skills_catalog():
    return {"skills":_SKILLS, "count":len(_SKILLS), "arbitrary_code_execution":False,
            "note":"Skills are declarative capabilities. Add implementations only behind explicit permission checks and tests."}
