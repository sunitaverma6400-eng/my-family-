import os
import sys
import threading
import time
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import keepalive  # noqa: E402
from app import create_app  # noqa: E402
from prompting import load_personas  # noqa: E402
from tests.test_m10 import FakeRouter  # noqa: E402

P = load_personas()

# 2026-12-05 00:00:00 UTC; in India (UTC+5:30) that is 05:30
T0 = 1796428800


def ist(hour, minute=0):
    """An epoch time that is hour:minute in India on that day."""
    return T0 - 330 * 60 + hour * 3600 + minute * 60


class Settings(unittest.TestCase):
    def test_window_parsing(self):
        self.assertEqual(keepalive.parse_window("7-23"), (7, 23))
        self.assertEqual(keepalive.parse_window("22-6"), (22, 6))
        self.assertEqual(keepalive.parse_window("7-24"), (7, 0))
        for bad in ("", None, "abc", "7", "7-7", "30-2", "-3-4", "7-x"):
            self.assertIsNone(keepalive.parse_window(bad), bad)

    def test_interval_is_clamped_and_zero_means_off(self):
        c = keepalive.clamp_interval
        self.assertEqual((c(None), c(""), c("60"), c("90"), c(" 45 ")), (60, 60, 60, 90, 45))
        self.assertEqual((c("0"), c("off"), c("OFF"), c("false"), c("-5")), (0, 0, 0, 0, 0))
        self.assertEqual((c("5"), c("99999"), c("abc")), (30, 840, 60))

    def test_from_env(self):
        f = keepalive.from_env
        self.assertIsNone(f({}))  # no address: local runs and tests
        self.assertIsNone(f({"RENDER_EXTERNAL_URL": "https://x.onrender.com", "KEEPALIVE_SECONDS": "0"}))
        self.assertIsNone(f({"KEEPALIVE_URL": "ftp://x"}))
        ka = f({"RENDER_EXTERNAL_URL": "https://x.onrender.com/"})
        self.assertEqual((ka.url, ka.interval, ka.window, ka.tz_minutes), ("https://x.onrender.com/health", 60, None, 330))
        ka = f({"RENDER_EXTERNAL_URL": "https://x.onrender.com", "KEEPALIVE_URL": "https://y.example", "KEEPALIVE_SECONDS": "120",
                "KEEPALIVE_HOURS": "7-23", "KEEPALIVE_TZ_MINUTES": "60"})
        self.assertEqual((ka.url, ka.interval, ka.window, ka.tz_minutes), ("https://y.example/health", 120, (7, 23), 60))
        self.assertEqual(f({"KEEPALIVE_URL": "https://y.example", "KEEPALIVE_TZ_MINUTES": "zzz"}).tz_minutes, 330)


class Window(unittest.TestCase):
    def test_daytime_window_in_india(self):
        ka = keepalive.KeepAlive("https://x", window=(7, 23))
        self.assertFalse(ka.in_window(ist(6, 59)))
        self.assertTrue(ka.in_window(ist(7, 0)))
        self.assertTrue(ka.in_window(ist(22, 59)))
        self.assertFalse(ka.in_window(ist(23, 0)))

    def test_window_across_midnight(self):
        ka = keepalive.KeepAlive("https://x", window=(22, 6))
        self.assertTrue(ka.in_window(ist(23)))
        self.assertTrue(ka.in_window(ist(2)))
        self.assertFalse(ka.in_window(ist(6)))
        self.assertFalse(ka.in_window(ist(12)))

    def test_no_window_means_always(self):
        ka = keepalive.KeepAlive("https://x")
        self.assertTrue(all(ka.in_window(ist(h)) for h in range(24)))


class Ticking(unittest.TestCase):
    def test_success_and_failure_counters(self):
        answers = [True, False, RuntimeError("down"), True]

        def fetch(url):
            a = answers.pop(0)
            if isinstance(a, Exception):
                raise a
            return a

        now = [ist(12)]
        ka = keepalive.KeepAlive("https://x/", fetch=fetch, clock=lambda: now[0])
        self.assertEqual(ka.url, "https://x/health")
        self.assertTrue(ka.tick())
        now[0] += 60
        self.assertFalse(ka.tick())
        self.assertFalse(ka.tick())  # an exception is a failed ping, never a crash
        s = ka.status()
        self.assertEqual((s["sent"], s["ok"], s["fail"], s["consecutive_fail"], s["last_error"]), (3, 1, 2, 2, "RuntimeError"))
        self.assertEqual(s["last_ok_ago_s"], 60)
        self.assertTrue(ka.tick())
        s = ka.status()
        self.assertEqual((s["consecutive_fail"], s["ok"], s["last_ok_ago_s"]), (0, 2, 0))

    def test_outside_hours_nothing_is_sent(self):
        calls = []
        ka = keepalive.KeepAlive("https://x", window=(7, 23), fetch=lambda u: calls.append(u) or True, clock=lambda: ist(3))
        self.assertIsNone(ka.tick())
        self.assertEqual((calls, ka.status()["skipped_outside_hours"], ka.status()["sent"]), ([], 1, 0))
        self.assertFalse(ka.status()["in_window_now"])

    def test_never_pinged_reports_minus_one(self):
        self.assertEqual(keepalive.KeepAlive("https://x").status()["last_ok_ago_s"], -1)


class Thread(unittest.TestCase):
    def test_thread_pings_repeatedly_and_stops(self):
        hit = threading.Event()
        count = []

        def fetch(url):
            count.append(url)
            if len(count) >= 3:
                hit.set()
            return True

        ka = keepalive.KeepAlive("https://x", interval=0.05, fetch=fetch)
        self.assertTrue(ka.start())
        self.assertFalse(ka.start())  # only once
        self.assertTrue(hit.wait(5))
        ka.stop()
        time.sleep(0.2)
        n = len(count)
        time.sleep(0.2)
        self.assertEqual(len(count), n)  # stopped
        self.assertTrue(all(u == "https://x/health" for u in count))


class InTheApp(unittest.TestCase):
    def test_keepalive_pings_do_not_count_as_traffic(self):
        c = create_app(router=FakeRouter(), personas=P, token="tok").test_client()
        before = c.get("/metrics", headers={"X-App-Token": "tok"}).get_json()["requests_total"]
        for _ in range(5):
            self.assertEqual(c.get("/health", headers={"X-Keepalive": "1"}).status_code, 200)
        after = c.get("/metrics", headers={"X-App-Token": "tok"}).get_json()["requests_total"]
        self.assertEqual(after, before + 1)  # only the first /metrics call itself
        c.get("/health")  # a real visitor does count
        self.assertEqual(c.get("/metrics", headers={"X-App-Token": "tok"}).get_json()["requests_total"], after + 2)

    def test_security_status_reports_keepalive_off_by_default(self):
        c = create_app(router=FakeRouter(), personas=P, token="tok").test_client()
        j = c.get("/security/status", headers={"X-App-Token": "tok"}).get_json()
        self.assertEqual(j["keepalive"], {"enabled": False})  # no RENDER_EXTERNAL_URL in tests

    def test_security_status_reports_keepalive_when_on(self):
        import app as appmod
        ka = keepalive.KeepAlive("https://x", fetch=lambda u: True, window=(7, 23))
        ka.tick()
        old = appmod.KEEPALIVE
        appmod.KEEPALIVE = ka
        try:
            c = create_app(router=FakeRouter(), personas=P, token="tok").test_client()
            j = c.get("/security/status", headers={"X-App-Token": "tok"}).get_json()["keepalive"]
        finally:
            appmod.KEEPALIVE = old
        self.assertTrue(j["enabled"])
        self.assertEqual((j["interval_s"], j["hours"]), (60, "7-23"))


if __name__ == "__main__":
    unittest.main()
