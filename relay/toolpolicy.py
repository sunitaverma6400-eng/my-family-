"""Tool policy (M17): every tool gets a permission level, timeout, rate limit and an audit record.

The model only PROPOSES calls (tools.py validates shape). This layer decides how each proposed call may run:
  level      auto     = low risk, may run without asking (the phone still applies its own autonomy rules)
             confirm  = risk != low: the phone must ask the user first, every time
  approval   "always" for consequential actions (send / delete / share / call / settings that reach other people
             or other apps): never auto, never remembered, never allowed by an automation rule.
  timeout_s  how long the phone should wait before giving up on the tool
  rate_per_min  relay-side ceiling on proposals, so a looping model cannot spam the phone
The audit log keeps WHAT happened (tool, who, outcome) and never the arguments' content.
"""
import threading
import time
from collections import deque

DEFAULT_TIMEOUT_S = 10
DEFAULT_RATE = {"low": 20, "high": 4}

# consequential = reaches other people, deletes, shares, spends, or changes how the phone behaves for a while
CONSEQUENTIAL = frozenset({
    "call_contact", "send_sms", "send_whatsapp", "share_text", "delete_file", "reply_notification",
    "dismiss_notifications", "clear_cache", "organise_downloads", "undo_organise", "restore_file", "edit_rule",
})

TIMEOUTS = {"screen_task": 300, "research": 40, "ask_family": 55, "camera_look": 30, "organise_downloads": 60,
            "find_file": 20, "search_in_app": 30, "delegate": 55, "weather": 20, "get_location": 25, "routine": 30, "exoplanet_finder": 25, "nature_nearby": 25, "species_info": 25, "translate": 20, "convert_currency": 15, "daily_briefing": 40, "scan_document": 30,
            "screenshot_explain": 30, "expense_summary": 30, "home_control": 15, "home_status": 15, "mail_inbox": 30, "mail_read": 30, "mqtt_publish": 15, "mqtt_read": 25, "offline_ai": 130, "sync_push": 60, "sync_pull": 60, "plugin_run": 30}
RATES = {"screen_task": 4, "research": 6, "ask_family": 6, "delegate": 6, "camera_look": 6, "set_alarm": 10,
         "set_timer": 10, "set_reminder": 10, "routine": 6, "weather": 10, "rocket_launches": 4, "space_today": 6, "asteroid_watch": 6, "translate": 12, "convert_currency": 10, "play_music": 10, "schedule_tool": 4, "mail_inbox": 6, "mail_read": 6, "mqtt_publish": 10, "offline_ai": 4, "sync_push": 3, "sync_pull": 3}


def policy(name, reg):
    t = reg["tools"][name]
    risk = t.get("risk", "high")
    return {
        "tool": name, "risk": risk,
        "level": "auto" if risk == "low" else "confirm",
        "approval": "always" if (name in CONSEQUENTIAL or risk != "low") else "by_autonomy",
        "timeout_s": TIMEOUTS.get(name, DEFAULT_TIMEOUT_S),
        "rate_per_min": RATES.get(name, DEFAULT_RATE["low"] if risk == "low" else DEFAULT_RATE["high"]),
        "audit": True,
    }


def registry(reg):
    return [policy(n, reg) for n in sorted(reg["tools"])]


class RateLimiter:
    """Sliding one-minute window per tool. Thread-safe; clock is injectable for tests."""

    def __init__(self, clock=time.time):
        self.clock, self._hits, self._lock = clock, {}, threading.Lock()

    def allow(self, tool, limit):
        now = self.clock()
        with self._lock:
            q = self._hits.setdefault(tool, deque())
            while q and now - q[0] >= 60:
                q.popleft()
            if len(q) >= limit:
                return False
            q.append(now)
            return True


class AuditLog:
    """Ring buffer of the last N tool decisions. No argument content, ever."""

    def __init__(self, size=300, clock=time.time):
        self.clock, self._rows, self._lock = clock, deque(maxlen=size), threading.Lock()

    def add(self, tool, character, status, note=""):
        with self._lock:
            self._rows.append({"ts": int(self.clock()), "tool": str(tool)[:40], "character": str(character)[:20],
                               "status": status, "note": str(note)[:80]})

    def recent(self, n=100):
        with self._lock:
            return list(self._rows)[-max(1, min(n, 300)):][::-1]


def apply(calls, character, reg, limiter, audit):
    """Annotate validated calls with their policy and drop those over the rate ceiling.
    Returns (calls, notes). Every call and every drop gets an audit row."""
    out, notes = [], []
    for c in calls:
        p = policy(c["name"], reg)
        if not limiter.allow(c["name"], p["rate_per_min"]):
            notes.append(f"dropped:{c['name']}:rate_limited")
            audit.add(c["name"], character, "rate_limited")
            continue
        audit.add(c["name"], character, "proposed", f"{p['level']}/{p['approval']}")
        out.append({**c, "level": p["level"], "approval": p["approval"], "timeout_s": p["timeout_s"],
                    "confirm": c.get("confirm", False) or p["approval"] == "always"})
    return out, notes
