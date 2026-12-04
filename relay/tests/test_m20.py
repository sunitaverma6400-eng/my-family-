import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import security  # noqa: E402
from app import create_app  # noqa: E402
from prompting import load_personas  # noqa: E402
from tests.test_m10 import FakeRouter  # noqa: E402

P = load_personas()


def client(token="old-secret", nxt=None, clock=None):
    kw = {"metrics_clock": clock} if clock else {}
    return create_app(router=FakeRouter(), personas=P, token=token, token_next=nxt if nxt is not None else "", **kw).test_client()


class TokenRotation(unittest.TestCase):
    def test_tokenset_checks_both_and_rejects_others(self):
        ts = security.TokenSet("a", "b")
        self.assertEqual((ts.check("a"), ts.check("b"), ts.check("c"), ts.check("")), ("current", "next", None, None))

    def test_next_equal_to_current_or_empty_is_ignored(self):
        self.assertEqual(security.TokenSet("a", "a").next, "")
        self.assertEqual(security.TokenSet("a", "").next, "")
        self.assertIsNone(security.TokenSet("a", "").check("a" * 2))

    def test_unconfigured_relay_still_503(self):
        self.assertEqual(client(token="").get("/security/status", headers={"X-App-Token": "x"}).status_code, 503)

    def test_both_tokens_work_during_rotation_and_old_stops_after(self):
        during = client("old-secret", "new-secret")
        for t in ("old-secret", "new-secret"):
            self.assertEqual(during.get("/audit", headers={"X-App-Token": t}).status_code, 200, t)
        self.assertEqual(during.get("/audit", headers={"X-App-Token": "nope"}).status_code, 401)
        after = client("new-secret", "")  # APP_TOKEN swapped, APP_TOKEN_NEXT removed
        self.assertEqual(after.get("/audit", headers={"X-App-Token": "old-secret"}).status_code, 401)
        self.assertEqual(after.get("/audit", headers={"X-App-Token": "new-secret"}).status_code, 200)

    def test_status_tells_which_slot_and_never_shows_a_secret(self):
        c = client("old-secret", "new-secret")
        a = c.get("/security/status", headers={"X-App-Token": "old-secret"}).get_json()
        b = c.get("/security/status", headers={"X-App-Token": "new-secret"}).get_json()
        self.assertEqual((a["token_slot"], a["rotation_in_progress"]), ("current", True))
        self.assertEqual(b["token_slot"], "next")
        self.assertIn("APP_TOKEN को यही नया मान", b["hint"])
        blob = str(a) + str(b)
        self.assertNotIn("old-secret", blob)
        self.assertNotIn("new-secret", blob)

    def test_status_without_rotation(self):
        j = client("s").get("/security/status", headers={"X-App-Token": "s"}).get_json()
        self.assertFalse(j["rotation_in_progress"])
        self.assertIn("APP_TOKEN_NEXT", j["hint"])

    def test_security_endpoints_need_token(self):
        c = client("s")
        self.assertEqual(c.get("/security/status").status_code, 401)
        self.assertEqual(c.get("/metrics").status_code, 401)


class Metrics(unittest.TestCase):
    def test_percentiles_and_counts(self):
        t = [1000.0]
        m = security.Metrics(clock=lambda: t[0])
        for ms in (10, 20, 30, 40, 1000):
            m.record("/chat", 200, ms)
        m.record("/chat", 502, 5)
        m.record("/audit", 401, 1)
        s = m.snapshot()
        self.assertEqual((s["requests_total"], s["errors_5xx_total"], s["unauthorized_total"]), (7, 1, 1))
        chat = next(r for r in s["routes"] if r["route"] == "/chat")
        self.assertEqual((chat["n"], chat["errors"]), (6, 1))
        self.assertEqual(chat["p95_ms"], 1000)
        self.assertEqual(s["last_15min"]["errors_5xx"], 1)

    def test_recent_window_forgets_old_rows(self):
        t = [0.0]
        m = security.Metrics(clock=lambda: t[0])
        m.record("/x", 500, 5)
        t[0] = 2000.0
        s = m.snapshot()
        self.assertEqual(s["errors_5xx_total"], 1)
        self.assertEqual(s["last_15min"]["errors_5xx"], 0)
        self.assertEqual(s["uptime_s"], 2000)

    def test_empty_snapshot_is_safe(self):
        s = security.Metrics().snapshot()
        self.assertEqual((s["requests_total"], s["window"]["p95_ms"], s["routes"]), (0, 0, []))

    def test_window_is_bounded(self):
        m = security.Metrics()
        for _ in range(security.WINDOW + 50):
            m.record("/x", 200, 1)
        s = m.snapshot()
        self.assertEqual(s["window"]["n"], security.WINDOW)
        self.assertEqual(s["requests_total"], security.WINDOW + 50)

    def test_endpoint_counts_requests_and_keeps_no_content(self):
        c = client("tok")
        h = {"X-App-Token": "tok"}
        c.get("/health")
        c.get("/audit")  # 401
        c.get("/audit", headers=h)
        j = c.get("/metrics", headers=h).get_json()
        self.assertGreaterEqual(j["requests_total"], 3)
        self.assertEqual(j["unauthorized_total"], 1)
        self.assertEqual(j["version"], __import__("contract").RELAY_VERSION)
        self.assertIn("providers", j)
        blob = str(j)
        self.assertNotIn("tok", blob.replace("token_rotation", "").replace("token", ""))

    def test_next_token_use_is_counted(self):
        c = client("old", "new")
        c.get("/audit", headers={"X-App-Token": "new"})
        j = c.get("/metrics", headers={"X-App-Token": "old"}).get_json()
        self.assertEqual(j["next_token_uses"], 1)


if __name__ == "__main__":
    unittest.main()
