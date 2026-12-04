"""Security and operations (M20): token rotation without downtime, and request metrics without content.

Token rotation: set APP_TOKEN_NEXT on Render to the new secret; the relay now accepts BOTH. Put the new token in the app.
When /security/status shows the app is on the "next" slot, set APP_TOKEN to the new value and delete APP_TOKEN_NEXT.
(There are no per-device sessions in this design: "revoke access" = change the token the app and the relay share.)

Metrics keep route, status code and duration only. Never headers, bodies, tokens or user text.
"""
import hmac
import threading
import time
from collections import deque

WINDOW = 500  # last N requests kept for percentiles and the recent error rate


class TokenSet:
    def __init__(self, current, nxt=""):
        self.current = current or ""
        nxt = nxt or ""
        self.next = nxt if nxt and nxt != self.current else ""

    def configured(self):
        return bool(self.current)

    def check(self, given):
        """-> "current" | "next" | None. Both secrets are always compared (no early exit that leaks which one is set)."""
        g = (given or "").encode()
        cur = hmac.compare_digest(g, self.current.encode()) if self.current else False
        nxt = hmac.compare_digest(g, self.next.encode()) if self.next else False
        return "current" if cur else ("next" if nxt else None)


def _pct(sorted_vals, p):
    if not sorted_vals:
        return 0
    k = max(0, min(len(sorted_vals) - 1, int(round(p * (len(sorted_vals) - 1)))))
    return sorted_vals[k]


class Metrics:
    def __init__(self, clock=time.time):
        self.clock = clock
        self.started = clock()
        self._lock = threading.Lock()
        self._rows = deque(maxlen=WINDOW)  # (ts, route, status, ms)
        self.total = 0
        self.errors_5xx = 0
        self.unauthorized = 0
        self.next_token_uses = 0

    def record(self, route, status, ms):
        with self._lock:
            self._rows.append((self.clock(), str(route)[:60], int(status), int(ms)))
            self.total += 1
            if status >= 500:
                self.errors_5xx += 1
            if status == 401:
                self.unauthorized += 1

    def note_next_token(self):
        with self._lock:
            self.next_token_uses += 1

    def snapshot(self):
        with self._lock:
            rows = list(self._rows)
            total, e5, e401, nxt = self.total, self.errors_5xx, self.unauthorized, self.next_token_uses
        now = self.clock()
        ms = sorted(r[3] for r in rows)
        recent = [r for r in rows if now - r[0] <= 900]  # last 15 minutes
        by = {}
        for _ts, route, status, dur in rows:
            b = by.setdefault(route, {"n": 0, "errors": 0, "ms": []})
            b["n"] += 1
            b["errors"] += 1 if status >= 500 else 0
            b["ms"].append(dur)
        routes = []
        for route, b in sorted(by.items(), key=lambda kv: -kv[1]["n"])[:12]:
            v = sorted(b["ms"])
            routes.append({"route": route, "n": b["n"], "errors": b["errors"], "p50_ms": _pct(v, 0.5), "p95_ms": _pct(v, 0.95)})
        return {
            "uptime_s": int(now - self.started), "requests_total": total, "errors_5xx_total": e5,
            "unauthorized_total": e401, "next_token_uses": nxt,
            "window": {"n": len(rows), "p50_ms": _pct(ms, 0.5), "p95_ms": _pct(ms, 0.95)},
            "last_15min": {"n": len(recent), "errors_5xx": sum(1 for r in recent if r[2] >= 500),
                           "unauthorized": sum(1 for r in recent if r[2] == 401)},
            "routes": routes,
        }
