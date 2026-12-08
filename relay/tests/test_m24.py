import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import toolpolicy as TP  # noqa: E402
import tools as T  # noqa: E402

NEW = ["get_location", "weather", "navigate", "read_calendar", "find_contact", "read_clipboard",
       "battery_status", "calculate", "routine"]
HIGH = {"get_location", "find_contact", "read_clipboard"}


def one(name, args, who="jarvis"):
    return T.validate_calls([{"name": name, "args": args}], T.allowed_for(who, list(T.REG["tools"])))


class M24Tools(unittest.TestCase):
    def test_registered_validated_and_given_to_jarvis(self):
        self.assertGreaterEqual(len(T.REG["tools"]), 49)
        for n in NEW:
            self.assertIn(n, T.REG["tools"])
            self.assertIn(n, T.VALIDATORS)
            self.assertIn(n, T.REG["permissions"]["jarvis"])

    def test_risk_levels(self):
        for n in NEW:
            want = "high" if n in HIGH else "low"
            self.assertEqual(T.REG["tools"][n]["risk"], want, n)
        calls, _ = one("find_contact", {"name": "Mummy"})
        self.assertTrue(calls[0]["confirm"])
        calls, _ = one("weather", {})
        self.assertFalse(calls[0]["confirm"])
        self.assertEqual(TP.policy("get_location", T.REG)["approval"], "always")

    def test_weather_args(self):
        c = one("weather", {})[0][0]["args"]
        self.assertEqual(c, {"city": "", "days": 1})
        self.assertEqual(one("weather", {"city": "  Pune ", "days": "2"})[0][0]["args"], {"city": "Pune", "days": 2})
        self.assertFalse(one("weather", {"days": 9})[0])

    def test_navigate_args(self):
        self.assertEqual(one("navigate", {"place": "Pune station"})[0][0]["args"]["mode"], "drive")
        self.assertEqual(one("navigate", {"place": "x", "mode": "WALK"})[0][0]["args"]["mode"], "walk")
        self.assertFalse(one("navigate", {"place": "x", "mode": "teleport"})[0])
        self.assertFalse(one("navigate", {})[0])

    def test_calendar_contact_calc(self):
        self.assertEqual(one("read_calendar", {})[0][0]["args"]["range"], "today")
        self.assertFalse(one("read_calendar", {"range": "year"})[0])
        self.assertFalse(one("find_contact", {})[0])
        self.assertEqual(one("calculate", {"expr": " 20% of 500 "})[0][0]["args"]["expr"], "20% of 500")
        self.assertFalse(one("calculate", {"expr": ""})[0])

    def test_routine_presets(self):
        for name in T.ROUTINE_PRESETS:
            self.assertEqual(one("routine", {"name": name})[0][0]["args"], {"name": name})
        # any other plain name is a routine saved on the phone; the phone says if it does not exist
        self.assertEqual(one("routine", {"name": "dance"})[0][0]["args"], {"name": "dance"})
        self.assertFalse(one("routine", {"name": "a;b"})[0])
        self.assertFalse(one("routine", {})[0])

    def test_routine_custom_steps(self):
        steps = [{"tool": "set_dnd", "args": {"on": True}}, {"tool": "set_brightness", "args": {"percent": 20}},
                 {"tool": "open_app", "args": {"app": "YouTube"}}]
        got = one("routine", {"name": "custom", "steps": steps})[0]
        self.assertEqual([s["tool"] for s in got[0]["args"]["steps"]], ["set_dnd", "set_brightness", "open_app"])
        self.assertFalse(got[0]["confirm"])

    def test_routine_rejects_risky_or_bad_steps(self):
        bad = [
            [{"tool": "send_sms", "args": {"contact": "a", "text": "b"}}],      # high-risk tool
            [{"tool": "delete_file", "args": {"name": "x"}}],
            [{"tool": "routine", "args": {"name": "focus"}}],                   # no nesting
            [{"tool": "set_brightness", "args": {"percent": 500}}],             # nested validation
            [{"tool": "open_app", "args": {"app": "YouTube"}}, {"tool": "torch", "args": {"on": True}}],  # open_app not last
            [],
            [{"tool": "torch", "args": {"on": True}}] * 7,
            "set_dnd",
        ]
        for steps in bad:
            self.assertFalse(one("routine", {"name": "custom", "steps": steps})[0], steps)

    def test_permissions(self):
        P = T.REG["permissions"]
        for who in P:
            for n in P[who]:
                self.assertIn(n, T.REG["tools"], (who, n))
        # personal-data readers stay with the assistants, not the analysts
        for n in ("get_location", "read_calendar", "find_contact", "read_clipboard", "routine"):
            self.assertNotIn(n, P["vision"])
            self.assertNotIn(n, P["karen"])
            self.assertNotIn(n, P["ultron"])
        self.assertIn("calculate", P["vision"])
        self.assertIn("weather", P["karen"])
        self.assertIn("get_location", P["friday"])


if __name__ == "__main__":
    unittest.main()
