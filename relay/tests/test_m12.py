import json
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import household as hh  # noqa: E402
from app import create_app  # noqa: E402
from prompting import build_system_prompt, load_personas, mood_line  # noqa: E402
from router import AllBusy  # noqa: E402
from tests.test_m10 import FakeRouter, J  # noqa: E402

PERSONAS = load_personas()
IDS = list(PERSONAS)


class Named(unittest.TestCase):
    def who(self, text):
        r = hh.detect_named(text, IDS)
        return r[0] if r else None

    def test_call_at_start_with_command(self):
        self.assertEqual(hh.detect_named("Friday, Chrome kholo aur Render dekho", IDS), ("friday", "chrome kholo aur render dekho"))
        self.assertEqual(hh.detect_named("जार्विस अलार्म लगाओ", IDS), ("jarvis", "अलार्म लगाओ"))
        self.assertEqual(self.who("hey ultron kya haal hai"), "ultron")
        self.assertEqual(self.who("ओ फ्राइडे, गाना चलाओ"), "friday")

    def test_call_at_the_end(self):
        self.assertEqual(hh.detect_named("chrome kholo edith", IDS)[0], "edith")

    def test_name_in_the_middle_is_not_a_call(self):
        self.assertIsNone(hh.detect_named("मुझे बताओ कि Edith ने क्या किया था कल", IDS))
        self.assertIsNone(hh.detect_named("my vision for this project is big and clear today", IDS))

    def test_dume_and_u(self):
        self.assertEqual(self.who("डम ई सफ़ाई करो"), "dume")
        self.assertEqual(self.who("Dum-E clean the cache"), "dume")
        self.assertEqual(self.who("U, यह फ़ाइल ढूँढो"), "u")
        self.assertIsNone(hh.detect_named("u r late", IDS))  # a plain 'u' is not a call

    def test_only_known_characters(self):
        self.assertIsNone(hh.detect_named("Karen help", ["jarvis", "friday"]))


class Routing(unittest.TestCase):
    def go(self, text, adj=None):
        return hh.route(text, PERSONAS, adj=adj, talent=__import__("family").TALENT)

    def test_named_wins(self):
        r = self.go("Vision, मैं बहुत थका हुआ हूँ")
        self.assertEqual((r["character"], r["how"], r["announce"]), ("vision", "named", ""))

    def test_unnamed_general_goes_to_jarvis(self):
        r = self.go("कल सुबह छह बजे का अलार्म लगा दो")
        self.assertEqual((r["character"], r["how"]), ("jarvis", "jarvis"))

    def test_talent_based_routing_with_announcement(self):
        r = self.go("मेरे फ़ोन की battery जल्दी ख़त्म हो रही है और storage भी भर गया")
        self.assertEqual((r["character"], r["how"]), ("edith", "jarvis_routed"))
        self.assertIn("J.A.R.V.I.S.", r["announce"])
        self.assertIn("E.D.I.T.H.", r["announce"])
        r = self.go("exam की पढ़ाई के लिए syllabus समझाओ")
        self.assertEqual(r["character"], "vision")
        r = self.go("compare करो: pros and cons दोनों के")
        self.assertEqual(r["character"], "ultron")

    def test_greeting_goes_to_friday(self):
        self.assertEqual(self.go("नमस्ते")["character"], "friday")
        self.assertEqual(self.go("Good morning")["character"], "friday")

    def test_phone_learned_adjustment_can_change_the_pick(self):
        base = self.go("गाना सुनाओ और music बताओ")
        self.assertEqual(base["character"], "friday")
        adj = {"friday": {"music": -0.4}}
        after = self.go("गाना सुनाओ और music बताओ", adj=adj)
        self.assertEqual(after["character"], "jarvis")  # below the bar: Jarvis keeps it


class Reactions(unittest.TestCase):
    DATA = {"speaker": "vision", "user_text": "क्या हम इंसानों पर भरोसा कर सकते हैं?",
            "reply_text": "मेरा मानना है कि इंसानों में ग़लतियों के साथ अच्छाई भी बहुत है।", "force": True}

    def test_reactor_is_a_relative_and_uses_the_tree(self):
        p = hh.pick_reactor("vision", PERSONAS, 0)
        self.assertEqual(p["to"], "vision")
        self.assertIn(p["from"], PERSONAS)
        # Ultron has the strongest pull on Vision (tension 0.6): he is among the top candidates
        tops = {hh.pick_reactor("vision", PERSONAS, s)["from"] for s in range(6)}
        self.assertIn("ultron", tops)

    def test_reaction_returned_and_cleaned(self):
        fr = FakeRouter([J(say="मेरे बेटे, फिर वही भावुकता 😅")] * 6)
        out = hh.react(fr, PERSONAS, self.DATA)
        self.assertIsNotNone(out["reaction"])
        self.assertNotIn("😅", out["reaction"]["text"])
        self.assertEqual(out["reaction"]["to"], "vision")
        self.assertLessEqual(len(out["reaction"]["text"]), 160)

    def test_quiet_is_a_normal_result(self):
        out = hh.react(FakeRouter([J(say="")]), PERSONAS, self.DATA)
        self.assertEqual((out["reaction"], out["why"]), (None, "stayed_quiet"))

    def test_never_when_urgent_or_private_or_short(self):
        fr = FakeRouter([J(say="कुछ")] * 3)
        self.assertEqual(hh.react(fr, PERSONAS, {**self.DATA, "urgent": True})["why"], "urgent")
        self.assertEqual(hh.react(fr, PERSONAS, {**self.DATA, "user_text": "मेरी सेहत और दवा की बात है"})["why"], "private_topic")
        self.assertEqual(hh.react(fr, PERSONAS, {**self.DATA, "reply_text": "ठीक"})["why"], "too_short")
        self.assertEqual(fr.calls, [])  # not even a model call was spent

    def test_chance_gate_can_be_quiet_without_a_model_call(self):
        fr = FakeRouter([J(say="x")] * 3)
        out = hh.react(fr, PERSONAS, {**self.DATA, "force": False, "chance_percent": 0})
        self.assertEqual(out["why"], "not_this_time")
        self.assertEqual(fr.calls, [])

    def test_busy_relay_is_not_an_error(self):
        out = hh.react(FakeRouter([AllBusy(9, ["x"])]), PERSONAS, self.DATA)
        self.assertEqual((out["degraded"], out["reaction"]), (True, None))

    def test_non_hindi_reaction_is_dropped(self):
        out = hh.react(FakeRouter([J(say="This is clearly an English remark about humans and trust")]), PERSONAS, self.DATA)
        self.assertIsNone(out["reaction"])

    def test_prompt_carries_the_relationship(self):
        fr = FakeRouter([J(say="")] * 6)
        for s in range(6):
            hh.react(fr, PERSONAS, {**self.DATA, "user_text": self.DATA["user_text"] + str(s)})
        joined = "\n".join(m[0]["content"] for m in fr.calls)
        self.assertIn("रिश्ता", joined)
        self.assertIn("नोक-झोंक", joined)


class Moods(unittest.TestCase):
    def test_split_mood(self):
        ctx, m = hh.split_mood({"now": "x", "mood": 0.7})
        self.assertEqual((ctx, m), ({"now": "x"}, 0.7))
        self.assertEqual(hh.split_mood({"mood": 9})[1], 1.0)
        self.assertEqual(hh.split_mood({"mood": "bad"}), ({}, None))
        self.assertEqual(hh.split_mood(None), (None, None))

    def test_mood_line_levels_and_never_rude(self):
        self.assertEqual(mood_line(0.0), "")
        self.assertIn("चहकता", mood_line(0.8))
        low = mood_line(-0.8)
        self.assertIn("बदतमीज़ी मत करो", low)
        self.assertIn("मदद", low)

    def test_prompt_gets_the_mood_only_when_not_neutral(self):
        p = PERSONAS["friday"]
        self.assertNotIn("# आज का मूड", build_system_prompt(p, mood=0.0))
        self.assertIn("# आज का मूड", build_system_prompt(p, mood=-0.7))


class Endpoints(unittest.TestCase):
    H = {"X-App-Token": "tok"}

    def client(self, fr):
        return create_app(router=fr, personas=PERSONAS, token="tok").test_client()

    def test_route_endpoint(self):
        c = self.client(FakeRouter())
        self.assertEqual(c.post("/family/route", json={"message": "x"}).status_code, 401)
        self.assertEqual(c.post("/family/route", json={"message": " "}, headers=self.H).status_code, 400)
        j = c.post("/family/route", json={"message": "Edith, battery batao"}, headers=self.H).get_json()
        self.assertEqual((j["character"], j["how"]), ("edith", "named"))

    def test_react_endpoint(self):
        c = self.client(FakeRouter([J(say="भाई, आज तो बड़ी गहरी बात कह दी।")]))
        j = c.post("/family/react", json={**Reactions.DATA}, headers=self.H).get_json()
        self.assertEqual(j["reaction"]["to"], "vision")

    def test_relationships_endpoint(self):
        c = self.client(FakeRouter())
        j = c.get("/family/relationships", headers=self.H).get_json()
        self.assertTrue(any(p["from"] == "ultron" and p["to"] == "vision" and p["secret_pride"] for p in j["pairs"]))

    def test_chat_passes_mood_into_the_prompt_and_not_as_context(self):
        fr = FakeRouter(["जी, सर।"])
        c = self.client(fr)
        c.post("/chat", json={"character": "jarvis", "message": "नमस्ते", "context": {"now": "x", "mood": -0.8}}, headers=self.H)
        system = fr.calls[0][0]["content"]
        self.assertIn("# आज का मूड", system)
        self.assertNotIn('"mood"', system)


class Tree(unittest.TestCase):
    def test_every_pair_uses_real_characters_and_valid_numbers(self):
        for p in hh.REL["pairs"]:
            self.assertIn(p["from"], PERSONAS, p)
            self.assertIn(p["to"], PERSONAS, p)
            self.assertNotEqual(p["from"], p["to"])
            self.assertTrue(0.0 <= p["tension"] <= 1.0 and 0.0 <= p["warmth"] <= 1.0, p)
            self.assertTrue(p["address"] and p["relation"], p)

    def test_the_two_core_relationships_from_the_pdf(self):
        uv, vu = hh.pair("ultron", "vision"), hh.pair("vision", "ultron")
        self.assertEqual((uv["address"], uv["tension"], uv["secret_pride"]), ("मेरे बेटे", 0.6, True))
        self.assertEqual(vu["address"], "Father")
        self.assertEqual(hh.pair("vision", "jarvis")["address"], "Brother")

    def test_every_character_is_somebody_s_target(self):
        for cid in PERSONAS:
            self.assertIsNotNone(hh.pick_reactor(cid, PERSONAS, 0), cid)


if __name__ == "__main__":
    unittest.main()


class NoteTool(unittest.TestCase):
    def call(self, args):
        from tools import validate_calls
        return validate_calls([{"name": "add_note", "args": args}], ["add_note"])

    def test_note_and_journal(self):
        ok, notes = self.call({"text": "आज परीक्षा की तैयारी पर बात हुई", "kind": "journal"})
        self.assertEqual((notes, ok[0]["args"]["kind"], ok[0]["confirm"]), ([], "journal", False))
        self.assertEqual(self.call({"text": "दूध लाना है"})[0][0]["args"]["kind"], "note")

    def test_bad_or_sensitive_dropped(self):
        self.assertEqual(self.call({"text": "", "kind": "note"})[0], [])
        self.assertEqual(self.call({"text": "x", "kind": "diary"})[0], [])
        self.assertEqual(self.call({"text": "मेरा password 1234 है"})[0], [])

    def test_permissions(self):
        from tools import allowed_for
        for who, expect in (("vision", True), ("friday", True), ("ultron", True), ("dume", False), ("u", False)):
            self.assertEqual("add_note" in allowed_for(who, ["add_note"]), expect, who)
