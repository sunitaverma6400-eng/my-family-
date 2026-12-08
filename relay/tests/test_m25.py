import json
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import tools as T  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
CATALOG = os.path.join(HERE, "..", "..", "android", "app", "src", "main", "assets", "tools_catalog.json")

NEW = ["space_today", "iss_now", "sky_tonight", "moon_phase", "planet_info", "weight_on_planet", "light_travel",
       "rocket_launches", "asteroid_watch", "earthquakes_now", "air_quality", "solar_storm", "sun_times",
       "species_info", "nature_nearby", "dna_translate", "body_facts", "drake_equation", "habitable_zone",
       "exoplanet_finder", "fermi_paradox"]
USES_LOCATION = {"sky_tonight", "air_quality", "sun_times", "nature_nearby"}


def load_catalog():
    with open(CATALOG, encoding="utf-8") as fh:
        return json.load(fh)


def one(name, args, who="jarvis"):
    return T.validate_calls([{"name": name, "args": args}], T.allowed_for(who, list(T.REG["tools"])))[0]


class M25Tools(unittest.TestCase):
    def test_registered_low_risk_and_validated(self):
        self.assertGreaterEqual(len(T.REG["tools"]), 70)
        for n in NEW:
            self.assertIn(n, T.VALIDATORS)
            self.assertEqual(T.REG["tools"][n]["risk"], "low", n)
            self.assertIn(n, T.REG["permissions"]["jarvis"])
            self.assertIn(n, T.REG["permissions"]["friday"])

    def test_defaults(self):
        self.assertEqual(one("planet_info", {})[0]["args"], {"planet": "earth"})
        self.assertEqual(one("weight_on_planet", {})[0]["args"], {"kg": 60, "planet": "all"})
        self.assertEqual(one("earthquakes_now", {})[0]["args"], {"min_mag": 4})
        self.assertEqual(one("species_info", {"name": " बाघ "})[0]["args"], {"name": "बाघ", "lang": "hi"})
        self.assertEqual(one("nature_nearby", {})[0]["args"], {"city": "", "kind": "all"})
        self.assertEqual(one("drake_equation", {})[0]["args"], {"preset": "moderate", "L": 0})
        self.assertEqual(one("habitable_zone", {})[0]["args"], {"star": "sun"})
        self.assertEqual(one("exoplanet_finder", {})[0]["args"], {"kind": "earthlike"})
        self.assertEqual(one("sky_tonight", {"city": "Pune"})[0]["args"], {"city": "Pune"})

    def test_bad_arguments_are_dropped(self):
        for name, args in [
            ("planet_info", {"planet": "krypton"}), ("weight_on_planet", {"kg": 0}), ("weight_on_planet", {"kg": 9999}),
            ("light_travel", {}), ("light_travel", {"to": "moon; rm -rf"}), ("earthquakes_now", {"min_mag": 1}),
            ("earthquakes_now", {"min_mag": 9}), ("species_info", {}), ("species_info", {"name": "x", "lang": "fr"}),
            ("nature_nearby", {"kind": "dragons"}), ("body_facts", {}), ("body_facts", {"topic": "soul"}),
            ("drake_equation", {"preset": "yolo"}), ("drake_equation", {"L": -1}), ("drake_equation", {"L": 10 ** 9}),
            ("habitable_zone", {"star": "death_star"}), ("exoplanet_finder", {"kind": "scary"}),
        ]:
            self.assertFalse(one(name, args), (name, args))

    def test_dna_validation(self):
        self.assertEqual(one("dna_translate", {"seq": "atg gcc\nTAA"})[0]["args"], {"seq": "ATGGCCTAA"})
        self.assertEqual(one("dna_translate", {"seq": "AUGGCC"})[0]["args"], {"seq": "AUGGCC"})
        for bad in ["", "AT", "ATGX", "ATGU", "hello", "A" * 301, 12345]:
            self.assertFalse(one("dna_translate", {"seq": bad}), bad)

    def test_who_gets_what(self):
        P = T.REG["permissions"]
        for n in NEW:
            self.assertIn(n, T.REG["tools"])
        for who in ("vision", "ultron", "dume", "u"):
            self.assertFalse(set(P[who]) & USES_LOCATION, who)
        self.assertIn("calculate", P["vision"])
        self.assertIn("exoplanet_finder", P["vision"])
        self.assertIn("planet_info", P["dume"])
        self.assertIn("moon_phase", P["karen"])
        self.assertIn("earthquakes_now", P["edith"])
        # nobody lost a tool they had before
        for who in P:
            self.assertEqual(len(P[who]), len(set(P[who])), who)

    def test_catalog_matches_registry(self):
        cat = load_catalog()
        self.assertEqual({c["name"] for c in cat}, set(T.REG["tools"]))
        self.assertEqual(len(cat), len({c["name"] for c in cat}))
        # the screen prints a heading whenever the category changes, so each category must be one block
        seen, prev = [], None
        for c in cat:
            if c["cat"] != prev:
                seen.append(c["cat"])
                prev = c["cat"]
        self.assertEqual(len(seen), len(set(seen)), seen)
        for c in cat:
            self.assertEqual(c["risk"], T.REG["tools"][c["name"]]["risk"], c["name"])

    def test_catalog_defaults_pass_the_relay_validators(self):
        cat = {c["name"]: c for c in load_catalog()}
        for n in NEW:
            args = {}
            for f in cat[n]["fields"]:
                if f["type"] == "choice":
                    for opt in f["options"]:  # every option the screen offers must be accepted
                        a = dict(args, **{f["key"]: opt})
                        for other in cat[n]["fields"]:
                            if other["key"] != f["key"] and other["key"] not in a and other["type"] == "text" and other["required"]:
                                a[other["key"]] = "x"
                        self.assertTrue(one(n, a), (n, f["key"], opt))
                    args[f["key"]] = f["def"]
                elif f["type"] == "int":
                    args[f["key"]] = int(f["def"])
                elif f["required"]:
                    args[f["key"]] = "ATGGCC" if n == "dna_translate" else "x"
            self.assertTrue(one(n, args), (n, args))


if __name__ == "__main__":
    unittest.main()
