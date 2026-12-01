"""The Stark Tower theme packs (android assets): valid, complete, readable (WCAG contrast), one per character."""
import glob
import json
import os
import unittest

ASSETS = os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))),
                      "android", "app", "src", "main", "assets", "themes")
KEYS = ("accent", "accent2", "bg", "bg2", "card", "fg", "dim", "error", "outline")
IDS = ("jarvis", "friday", "edith", "vision", "ultron", "dume", "u", "karen", "room")


def rgb(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) / 255 for i in (0, 2, 4))


def lum(h):
    f = lambda c: c / 12.92 if c <= 0.03928 else ((c + 0.055) / 1.055) ** 2.4  # noqa: E731
    r, g, b = (f(c) for c in rgb(h))
    return 0.2126 * r + 0.7152 * g + 0.0722 * b


def contrast(a, b):
    la, lb = sorted((lum(a), lum(b)), reverse=True)
    return (la + 0.05) / (lb + 0.05)


def _read(p):
    with open(p, encoding="utf-8") as f:
        return json.load(f)


def load():
    return {os.path.basename(p)[:-5]: _read(p) for p in glob.glob(os.path.join(ASSETS, "*.json"))}


@unittest.skipUnless(os.path.isdir(ASSETS), "android assets are not next to the relay (relay-only checkout)")
class Packs(unittest.TestCase):
    def test_one_pack_per_character_plus_the_neutral_room(self):
        self.assertEqual(set(load()), set(IDS))

    def test_every_pack_is_complete_and_valid(self):
        for pid, p in load().items():
            self.assertEqual(p["id"], pid)
            for k in KEYS:
                self.assertRegex(p["palette"][k], r"^#[0-9A-Fa-f]{6}$", f"{pid}.{k}")
            self.assertIn(p["type"]["family"], ("sans", "serif", "mono", "cursive", "condensed", "rounded"), pid)
            self.assertIn(p["shape"]["style"], ("round", "cut"), pid)
            self.assertTrue(0 <= p["shape"]["radius"] <= 40, pid)
            self.assertTrue(0.0 <= p["shape"]["glow"] <= 1.0, pid)
            self.assertIn(p["motion"]["style"], ("smooth", "bounce", "snap", "glitch", "slow", "wobble"), pid)
            self.assertTrue(0.5 <= p["motion"]["speed"] <= 2.0, pid)
            self.assertIn(p["haptic"], ("tick", "soft", "double", "buzz", "none"), pid)
            self.assertIn(p["loader"], ("rings", "orb", "scan", "gem", "glitch", "gear"), pid)
            self.assertIn(p["sound"]["tone"], ("chime", "ping", "click", "soft", "glitch", "beeps"), pid)

    def test_text_is_readable_on_every_surface(self):
        for pid, p in load().items():
            pal = p["palette"]
            for surface in ("bg", "bg2", "card"):
                self.assertGreaterEqual(contrast(pal["fg"], pal[surface]), 7.0, f"{pid}: fg on {surface}")
                self.assertGreaterEqual(contrast(pal["dim"], pal[surface]), 4.5, f"{pid}: dim on {surface}")
                self.assertGreaterEqual(contrast(pal["accent"], pal[surface]), 4.5, f"{pid}: accent on {surface}")
                self.assertGreaterEqual(contrast(pal["error"], pal[surface]), 4.5, f"{pid}: error on {surface}")

    def test_characters_stay_visually_distinct(self):
        accents = {pid: load()[pid]["palette"]["accent"] for pid in IDS if pid != "room"}
        # Dum-E and U are siblings and may share a family colour; everyone else has their own
        distinct = {v for k, v in accents.items() if k not in ("u",)}
        self.assertEqual(len(distinct), len(accents) - 1)

    def test_the_two_robots_are_clumsy_and_the_butler_is_smooth(self):
        d = load()
        self.assertEqual(d["dume"]["motion"]["style"], "wobble")
        self.assertEqual(d["jarvis"]["motion"]["style"], "smooth")
        self.assertEqual(d["ultron"]["motion"]["style"], "glitch")
        self.assertTrue(d["edith"]["shape"]["scan"])

    def test_unicode_titles_are_kept(self):
        self.assertIn("नीला", load()["jarvis"]["title"])


if __name__ == "__main__":
    unittest.main()
