import json
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import tools as T  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
CATALOG = os.path.join(HERE, "..", "..", "android", "app", "src", "main", "assets", "tools_catalog.json")

NEW = ["mail_setup", "mail_inbox", "mail_read", "mqtt_setup", "mqtt_publish", "mqtt_read", "translate_live", "plugin_save",
       "plugin_list", "plugin_run", "plugin_delete", "sync_setup", "sync_push", "sync_pull", "offline_ai"]
HIGH = {"mail_setup", "mail_inbox", "mail_read", "mqtt_setup", "mqtt_publish", "plugin_save", "plugin_run", "plugin_delete",
        "sync_setup", "sync_push", "sync_pull"}
SCREEN_ONLY = {"vault_save", "vault_delete", "home_setup", "mail_setup", "mqtt_setup", "plugin_save", "plugin_delete", "sync_setup"}
GIST = "a1b2c3d4e5f60718293a4b5c6d7e8f90"


def one(name, args, who="jarvis"):
    return T.validate_calls([{"name": name, "args": args}], T.allowed_for(who, list(T.REG["tools"])))[0]


def load_catalog():
    with open(CATALOG, encoding="utf-8") as fh:
        return json.load(fh)


class M27Tools(unittest.TestCase):
    def test_registered_and_risk(self):
        self.assertEqual(len(T.REG["tools"]), 106)
        for n in NEW:
            self.assertIn(n, T.VALIDATORS)
            self.assertEqual(T.REG["tools"][n]["risk"], "high" if n in HIGH else "low", n)
        for n in ("mqtt_read", "translate_live", "plugin_list", "offline_ai"):
            self.assertFalse(one(n, {"topic": "a/b", "question": "x"})[0]["confirm"] if n != "plugin_list" else one(n, {})[0]["confirm"], n)

    def test_logins_and_tokens_are_screen_only(self):
        self.assertEqual(set(T.REG["screen_only"]), SCREEN_ONLY)
        for who in T.REG["permissions"]:
            self.assertFalse(set(T.allowed_for(who, list(T.REG["tools"]))) & SCREEN_ONLY, who)
        for n, args in [("mail_setup", {"user": "a@b.com", "password": "abcdefghijklmnop"}),
                        ("mqtt_setup", {"host": "broker.local"}), ("plugin_save", {"name": "x", "url": "https://a.example.com"}),
                        ("plugin_delete", {"name": "x"}), ("sync_setup", {"token": "g" * 30, "passphrase": "secret-phrase"})]:
            self.assertFalse(one(n, args), n)  # even Jarvis cannot be asked to run them

    def test_mail(self):
        a = T.VALIDATORS["mail_setup"]({"user": "me@gmail.com", "password": "abcd efgh ijkl mnop"})
        self.assertEqual(a, {"host": "imap.gmail.com", "port": 993, "user": "me@gmail.com", "password": "abcdefghijklmnop"})
        for bad in [{"user": "u", "password": "short"}, {"user": "u", "password": "पासवर्ड123456"}, {"user": "u", "password": "x" * 80},
                    {"user": "u", "password": "abcdefghijkl", "host": "bad host"}, {"user": "u", "password": "abcdefghijkl", "port": 0},
                    {"user": "u", "password": "abcdefghijkl", "port": 70000}, {"user": "", "password": "abcdefghijkl"}]:
            with self.assertRaises(ValueError, msg=bad):
                T.VALIDATORS["mail_setup"](bad)
        self.assertEqual(one("mail_inbox", {})[0]["args"], {"mode": "unread", "count": 5})
        self.assertEqual(one("mail_read", {})[0]["args"], {"mode": "unread", "which": 1})
        for n, bad in [("mail_inbox", {"count": 11}), ("mail_inbox", {"mode": "all"}), ("mail_read", {"which": 0})]:
            self.assertFalse(one(n, bad), (n, bad))
        for n in ("mail_inbox", "mail_read"):
            self.assertTrue(one(n, {})[0]["confirm"])

    def test_mqtt(self):
        a = one("mqtt_publish", {"topic": "home/light/living", "message": "ON"})[0]
        self.assertEqual(a["args"], {"topic": "home/light/living", "message": "ON", "retain": False})
        self.assertTrue(a["confirm"])
        for bad in ["home/+/x", "home/#", "$SYS/broker", "", "a b", "x" * 200, "होम/लाइट"]:
            self.assertFalse(one("mqtt_publish", {"topic": bad, "message": "x"}), bad)
        self.assertFalse(one("mqtt_publish", {"topic": "a/b"}))
        self.assertEqual(len(one("mqtt_publish", {"topic": "a/b", "message": "y" * 900})[0]["args"]["message"]), 500)
        self.assertEqual(one("mqtt_read", {"topic": "home/#"})[0]["args"], {"topic": "home/#", "wait": 5})
        self.assertTrue(one("mqtt_read", {"topic": "home/+/temp", "wait": 15}))
        for bad in ["home/#/x", "ho#me", "", "a b"]:
            self.assertFalse(one("mqtt_read", {"topic": bad}), bad)
        self.assertFalse(one("mqtt_read", {"topic": "a/b", "wait": 16}))
        self.assertEqual(T.VALIDATORS["mqtt_setup"]({"host": "192.168.1.5"}), {"host": "192.168.1.5", "port": 1883, "user": "", "password": "", "tls": False})

    def test_translate_live(self):
        self.assertEqual(one("translate_live", {})[0]["args"], {"a": "hi", "b": "en"})
        self.assertEqual(one("translate_live", {"a": "TA", "b": "zh-CN"})[0]["args"], {"a": "ta", "b": "zh-cn"})
        self.assertFalse(one("translate_live", {"a": "klingon"}))

    def test_plugins(self):
        ok = T.VALIDATORS["plugin_save"]({"name": "Lights", "url": "https://hooks.example.com/trigger/{input}?k=1", "method": "POST", "body": "{\"v\": \"{input}\"}", "auth": "Bearer abc"})
        self.assertEqual((ok["method"], ok["auth"]), ("post", "Bearer abc"))
        for bad in ["http://a.example.com", "ftp://a.example.com", "https://", "https://a b.com", "javascript:alert(1)", "https://x.com/a\nb", "//a.example.com"]:
            with self.assertRaises(ValueError, msg=bad):
                T.VALIDATORS["plugin_save"]({"name": "x", "url": bad})
        with self.assertRaises(ValueError):
            T.VALIDATORS["plugin_save"]({"name": "x", "url": "https://a.example.com", "auth": "bad\nheader"})
        self.assertEqual(one("plugin_list", {})[0]["args"], {})
        a = one("plugin_run", {"name": "Lights", "input": "on"})[0]
        self.assertTrue(a["confirm"])
        self.assertEqual(a["args"], {"name": "Lights", "input": "on"})
        self.assertFalse(one("plugin_run", {"name": "a;b"}))
        self.assertFalse(one("plugin_run", {}))

    def test_sync(self):
        a = T.VALIDATORS["sync_setup"]({"token": "ghp_" + "a" * 30, "passphrase": "my long phrase", "gist_id": GIST})
        self.assertEqual(a["gist_id"], GIST)
        self.assertEqual(T.VALIDATORS["sync_setup"]({"token": "github_pat_" + "A1" * 20, "passphrase": "x"})["gist_id"], "")
        for bad in [{"token": "short", "passphrase": "x"}, {"token": "g" * 30, "passphrase": ""}, {"token": "g" * 30 + " spaces", "passphrase": "x"},
                    {"token": "g" * 30, "passphrase": "x", "gist_id": "not-hex"}]:
            with self.assertRaises(ValueError, msg=bad):
                T.VALIDATORS["sync_setup"](bad)
        for n in ("sync_push", "sync_pull"):
            self.assertTrue(one(n, {})[0]["confirm"], n)
            self.assertEqual(one(n, {})[0]["args"], {})

    def test_offline_ai(self):
        self.assertEqual(one("offline_ai", {"question": " चाँद क्या है? "})[0]["args"], {"question": "चाँद क्या है?"})
        self.assertFalse(one("offline_ai", {}))

    def test_who_gets_what(self):
        P = T.REG["permissions"]
        for n in ("sync_push", "sync_pull"):
            for who in ("friday", "edith", "vision", "ultron", "dume", "u", "karen"):
                self.assertNotIn(n, P[who], (n, who))
        for n in ("mail_inbox", "mail_read", "mqtt_publish", "plugin_run"):
            self.assertIn(n, P["friday"])
            for who in ("edith", "vision", "ultron", "dume", "u", "karen"):
                self.assertNotIn(n, P[who], (n, who))
        self.assertIn("translate_live", P["dume"])
        self.assertIn("mqtt_read", P["edith"])

    def test_catalog(self):
        cat = {c["name"]: c for c in load_catalog()}
        self.assertEqual(set(cat), set(T.REG["tools"]))
        seen, prev = [], None
        for c in load_catalog():
            if c["cat"] != prev:
                seen.append(c["cat"])
                prev = c["cat"]
        self.assertEqual(len(seen), len(set(seen)), seen)
        samples = {"user": "me@gmail.com", "password": "abcdefghijklmnop", "host": "broker.local", "topic": "home/light", "message": "ON",
                   "token": "g" * 30, "passphrase": "phrase", "name": "Lights", "url": "https://hooks.example.com/x", "question": "सवाल"}
        for n in NEW:
            c = cat[n]
            self.assertEqual(c["risk"], T.REG["tools"][n]["risk"], n)
            self.assertEqual(c["who"] == [], n in SCREEN_ONLY, n)
            args = {}
            for f in c["fields"]:
                if f["type"] == "choice":
                    args[f["key"]] = f["def"]
                elif f["type"] == "int":
                    args[f["key"]] = int(f["def"])
                elif f["required"]:
                    args[f["key"]] = f["def"] or samples.get(f["key"], "x")
            check = (lambda a: T.VALIDATORS[n](a)) if n in SCREEN_ONLY else (lambda a: one(n, a))
            self.assertTrue(check(args), (n, args))
            for f in c["fields"]:
                if f["type"] == "choice":
                    for opt in f["options"]:
                        self.assertTrue(check(dict(args, **{f["key"]: opt})), (n, f["key"], opt))
        self.assertEqual({o for f in cat["translate_live"]["fields"] for o in f["options"]}, set(T.LANGS))


if __name__ == "__main__":
    unittest.main()
