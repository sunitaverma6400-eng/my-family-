import json
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import tools as T  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
CATALOG = os.path.join(HERE, "..", "..", "android", "app", "src", "main", "assets", "tools_catalog.json")

NEW = ["daily_briefing", "notification_digest", "translate", "convert_currency", "play_music", "compose_email", "missed_calls",
       "expense_summary", "screenshot_explain", "scan_document", "vault_save", "vault_get", "vault_list", "vault_delete",
       "schedule_tool", "routine_save", "routine_list", "routine_delete", "home_setup", "home_status", "home_control"]
HIGH = {"missed_calls", "expense_summary", "screenshot_explain", "scan_document", "vault_save", "vault_get", "vault_list",
        "vault_delete", "schedule_tool", "home_setup", "home_control"}
SCREEN_ONLY = {"vault_save", "vault_delete", "home_setup"}
TOKEN = "x" * 40


def one(name, args, who="jarvis"):
    return T.validate_calls([{"name": name, "args": args}], T.allowed_for(who, list(T.REG["tools"])))[0]


def load_catalog():
    with open(CATALOG, encoding="utf-8") as fh:
        return json.load(fh)


class M26Tools(unittest.TestCase):
    def test_registered_and_risk(self):
        self.assertGreaterEqual(len(T.REG["tools"]), 91)
        for n in NEW:
            self.assertIn(n, T.VALIDATORS)
            self.assertEqual(T.REG["tools"][n]["risk"], "high" if n in HIGH else "low", n)

    def test_screen_only_tools_never_reach_the_ai(self):
        self.assertTrue(SCREEN_ONLY <= set(T.REG["screen_only"]))
        for who in T.REG["permissions"]:
            allowed = T.allowed_for(who, list(T.REG["tools"]))
            self.assertFalse(set(allowed) & SCREEN_ONLY, who)
        # even Jarvis, who "has everything", cannot be told to save a secret or a login
        for n in SCREEN_ONLY:
            args = {"vault_save": {"label": "wifi", "secret": "abc"}, "vault_delete": {"label": "wifi"},
                    "home_setup": {"url": "https://ha.example.com", "token": TOKEN}}[n]
            self.assertFalse(one(n, args), n)

    def test_vault_get_and_list_go_to_jarvis_only(self):
        P = T.REG["permissions"]
        for n in ("vault_get", "vault_list", "expense_summary", "screenshot_explain", "scan_document"):
            self.assertIn(n, P["jarvis"])
            for who in ("friday", "vision", "ultron", "dume", "u", "karen"):
                self.assertNotIn(n, P[who], (n, who))
        # the vision endpoint is gated by camera_look, so only its holders may get the picture tools
        for n in ("screenshot_explain", "scan_document"):
            for who, perms in P.items():
                if n in perms:
                    self.assertIn("camera_look", perms, (n, who))

    def test_translate(self):
        a = one("translate", {"text": " नमस्ते दोस्त ", "to": "EN"})[0]["args"]
        self.assertEqual(a, {"text": "नमस्ते दोस्त", "to": "en", "from": "auto"})
        self.assertEqual(one("translate", {"text": "hi", "to": "zh-CN", "from": "hi"})[0]["args"]["to"], "zh-cn")
        for bad in [{"text": "", "to": "en"}, {"text": "x", "to": "klingon"}, {"text": "x"}, {"text": "x", "to": "en", "from": "xx"}]:
            self.assertFalse(one("translate", bad), bad)
        self.assertEqual(len(one("translate", {"text": "a" * 900, "to": "hi"})[0]["args"]["text"]), 400)

    def test_currency(self):
        a = one("convert_currency", {"amount": "1,250.5", "from": "usd", "to": "inr"})[0]["args"]
        self.assertEqual(a, {"amount": 1250.5, "from": "USD", "to": "INR"})
        self.assertEqual(one("convert_currency", {"from": "EUR", "to": "GBP"})[0]["args"]["amount"], 1.0)
        for bad in [{"amount": 0, "from": "USD", "to": "INR"}, {"amount": -5, "from": "USD", "to": "INR"},
                    {"amount": "abc", "from": "USD", "to": "INR"}, {"amount": True, "from": "USD", "to": "INR"},
                    {"amount": 1, "from": "US", "to": "INR"}, {"amount": 1, "from": "USD", "to": "RS."},
                    {"amount": 1e15, "from": "USD", "to": "INR"}, {"amount": float("nan"), "from": "USD", "to": "INR"}]:
            self.assertFalse(one("convert_currency", bad), bad)

    def test_music_and_email(self):
        self.assertEqual(one("play_music", {"query": "Arijit Singh"})[0]["args"], {"query": "Arijit Singh", "app": "auto"})
        self.assertFalse(one("play_music", {"query": "x", "app": "tape"}))
        self.assertFalse(one("play_music", {}))
        a = one("compose_email", {"to": "a@b.com", "subject": "Hi", "body": "line1\nline2"})[0]["args"]
        self.assertEqual(a["body"], "line1\nline2")
        self.assertEqual(one("compose_email", {"subject": "Hi"})[0]["args"]["to"], "")
        for bad_to in ["not-an-email", "a@b", "a@b.com, c@d.com", "javascript:alert(1)"]:
            self.assertFalse(one("compose_email", {"to": bad_to}), bad_to)

    def test_calls_sms_and_vision_args(self):
        self.assertEqual(one("missed_calls", {})[0]["args"], {"days": 7})
        self.assertEqual(one("expense_summary", {})[0]["args"], {"days": 30})
        self.assertFalse(one("missed_calls", {"days": 31}))
        self.assertFalse(one("expense_summary", {"days": 0}))
        self.assertEqual(one("scan_document", {})[0]["args"], {"save_pdf": True})
        self.assertEqual(one("scan_document", {"save_pdf": "false"})[0]["args"], {"save_pdf": False})
        self.assertEqual(one("screenshot_explain", {})[0]["args"], {"question": ""})
        for n in ("missed_calls", "expense_summary", "screenshot_explain", "scan_document"):
            self.assertTrue(one(n, {})[0]["confirm"], n)

    def test_vault_get_list_args(self):
        self.assertEqual(one("vault_get", {"label": " Wifi Ghar "})[0]["args"], {"label": "Wifi Ghar"})
        self.assertFalse(one("vault_get", {}))
        self.assertEqual(one("vault_list", {})[0]["args"], {})
        self.assertTrue(one("vault_get", {"label": "x"})[0]["confirm"])

    def test_schedule_tool(self):
        a = one("schedule_tool", {"tool": "daily_briefing", "at": "7:30"})[0]["args"]
        self.assertEqual(a, {"tool": "daily_briefing", "at": "07:30", "repeat": "daily", "args": {"city": ""}})
        a = one("schedule_tool", {"tool": "set_dnd", "at": "22:00", "repeat": "weekdays", "args": {"on": True}})[0]
        self.assertTrue(a["confirm"])
        self.assertEqual(a["args"]["repeat"], "weekdays")
        for bad in [
            {"tool": "send_sms", "at": "07:30"}, {"tool": "delete_file", "at": "07:30"}, {"tool": "schedule_tool", "at": "07:30"},
            {"tool": "daily_briefing", "at": "25:00"}, {"tool": "daily_briefing", "at": "7:5"}, {"tool": "daily_briefing"},
            {"tool": "daily_briefing", "at": "07:30", "repeat": "monthly"},
            {"tool": "routine", "at": "07:30"},  # routine needs its own name
            {"tool": "set_brightness", "at": "07:30", "args": {"percent": 999}},
        ]:
            self.assertFalse(one("schedule_tool", bad), bad)
        self.assertTrue(one("schedule_tool", {"tool": "routine", "at": "07:30", "args": {"name": "good_morning"}}))
        for t in T.SCHEDULABLE:
            self.assertEqual(T.REG["tools"][t]["risk"], "low", t)  # a schedule can never start something that needs a "yes"

    def test_saved_routines(self):
        steps = [{"tool": "set_dnd", "args": {"on": True}}, {"tool": "set_brightness", "args": {"percent": 30}}]
        a = one("routine_save", {"name": "padhai", "steps": steps})[0]["args"]
        self.assertEqual(a["name"], "padhai")
        self.assertEqual(len(a["steps"]), 2)
        self.assertTrue(one("routine_save", {"name": "पढ़ाई मोड", "steps": steps}))
        for bad in [
            {"name": "focus", "steps": steps}, {"name": "custom", "steps": steps}, {"name": "", "steps": steps},
            {"name": "a;b", "steps": steps}, {"name": "x", "steps": []}, {"name": "x"},
            {"name": "x", "steps": [{"tool": "send_sms", "args": {}}]},
            {"name": "x", "steps": [{"tool": "open_app", "args": {"app": "YouTube"}}, {"tool": "torch", "args": {"on": True}}]},
            {"name": "x", "steps": steps * 4},
        ]:
            self.assertFalse(one("routine_save", bad), bad)
        # a saved name can be run with the ordinary routine tool; presets keep working
        self.assertEqual(one("routine", {"name": "padhai"})[0]["args"], {"name": "padhai"})
        self.assertEqual(one("routine", {"name": "Good_Night"})[0]["args"], {"name": "good_night"})
        self.assertEqual(one("routine_delete", {"name": "padhai"})[0]["args"], {"name": "padhai"})
        self.assertEqual(one("routine_list", {})[0]["args"], {})

    def test_home_assistant(self):
        ok = [("https://ha.example.com", "https://ha.example.com"), ("https://ha.example.com:8123/", "https://ha.example.com:8123"),
              ("http://homeassistant.local:8123", "http://homeassistant.local:8123")]
        for url, want in ok:
            self.assertEqual(T._ha_url(url), want)
        for bad in ["http://192.168.1.5:8123", "http://ha.example.com", "ftp://x.com", "homeassistant.local", "https://", "http://homeassistant.local.evil.com",
                    "https://ha.example.com/ x", ""]:
            with self.assertRaises(ValueError, msg=bad):
                T._ha_url(bad)
        with self.assertRaises(ValueError):
            T._ha_token("short")
        with self.assertRaises(ValueError):
            T._ha_token("has spaces " * 5)
        self.assertEqual(one("home_status", {})[0]["args"], {"filter": "", "domain": "all"})
        self.assertFalse(one("home_status", {"domain": "alarm"}))
        a = one("home_control", {"entity": "Bedroom light", "action": "OFF"})[0]
        self.assertEqual(a["args"], {"entity": "Bedroom light", "action": "off"})
        self.assertTrue(a["confirm"])
        self.assertFalse(one("home_control", {"entity": "x", "action": "explode"}))

    def test_catalog_has_every_tool_and_its_defaults_validate(self):
        cat = {c["name"]: c for c in load_catalog()}
        self.assertEqual(set(cat), set(T.REG["tools"]))
        samples = {"text": "सुबह", "name": "padhai", "label": "wifi", "secret": "abc", "url": "https://ha.example.com",
                   "token": TOKEN, "entity": "Bedroom light", "query": "Arijit", "seq": "ATGGCC", "amount": "100"}
        for n in NEW:
            c = cat[n]
            self.assertEqual(c["risk"], T.REG["tools"][n]["risk"], n)
            args = {}
            for f in c["fields"]:
                if f["type"] == "choice":
                    args[f["key"]] = f["def"]
                elif f["type"] == "int":
                    args[f["key"]] = int(f["def"])
                elif f["required"]:
                    args[f["key"]] = f["def"] or samples.get(f["key"], "x")
                elif f["def"]:
                    args[f["key"]] = f["def"]
            if n in ("routine_save", "schedule_tool"):
                continue  # these are chat-mode: the AI fills in the steps / arguments
            if n in SCREEN_ONLY:
                # screen-only tools are checked by the validator directly, because the AI path refuses them by design
                self.assertTrue(T.VALIDATORS[n](args), n)
            else:
                self.assertTrue(one(n, args), (n, args))
            for f in c["fields"]:
                if f["type"] == "choice":
                    for opt in f["options"]:
                        a = dict(args, **{f["key"]: opt})
                        if n in SCREEN_ONLY:
                            T.VALIDATORS[n](a)
                        else:
                            self.assertTrue(one(n, a), (n, f["key"], opt))
        # schedule choices all pass the relay's own list
        sched = {o for f in cat["schedule_tool"]["fields"] if f["key"] == "tool" for o in f["options"]}
        self.assertEqual(sched, set(T.SCHEDULABLE))
        for who in ("jarvis",):
            self.assertEqual(cat["vault_save"]["who"], [])


if __name__ == "__main__":
    unittest.main()
