import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import room as rm  # noqa: E402
from app import create_app  # noqa: E402
from prompting import load_personas  # noqa: E402
from router import AllBusy  # noqa: E402
from tests.test_m10 import FakeRouter, J  # noqa: E402

P = load_personas()


def U(t):
    return {"who": "user", "text": t}


class Plan(unittest.TestCase):
    def test_debrief_starts_with_the_one_who_did_the_task(self):
        s = rm.plan_scene("debrief", "Render की जाँच", "friday", P)
        self.assertEqual(s["participants"][0], "friday")
        self.assertEqual(s["opener"], "friday")
        self.assertTrue(3 <= len(s["participants"]) <= 4)
        self.assertEqual(s["max_turns"], 6)

    def test_muted_never_take_part_and_too_few_cancels(self):
        s = rm.plan_scene("planning", "", "", P, muted=["ultron", "jarvis"])
        self.assertNotIn("ultron", s["participants"])
        self.assertNotIn("jarvis", s["participants"])
        self.assertNotIn(s["opener"], ("ultron", "jarvis"))
        self.assertIsNone(rm.plan_scene("planning", "", "", P, muted=[c for c in P if c not in ("friday",)]))

    def test_banter_is_built_from_the_strongest_relationships(self):
        casts = {tuple(rm.plan_scene("banter", "", "", P, seed_text=str(i))["participants"]) for i in range(12)}
        flat = {c for cast in casts for c in cast}
        self.assertIn("ultron", flat)
        self.assertIn("vision", flat)
        for cast in casts:
            self.assertEqual(len(set(cast)), len(cast))

    def test_turn_limit_is_clamped(self):
        self.assertEqual(rm.plan_scene("banter", "", "", P, max_turns=500)["max_turns"], 12)
        self.assertEqual(rm.plan_scene("banter", "", "", P, max_turns=0)["max_turns"], 2)
        self.assertEqual(rm.plan_scene("banter", "", "", P, max_turns="x")["max_turns"], 6)

    def test_unknown_type_becomes_banter(self):
        self.assertEqual(rm.plan_scene("nonsense", "", "", P)["type"], "banter")

    def test_morning_and_night_casts_make_sense(self):
        self.assertEqual(rm.plan_scene("morning", "", "", P)["opener"], "jarvis")
        n = rm.plan_scene("night", "", "", P)
        self.assertEqual(n["opener"], "friday")
        self.assertIn("vision", n["participants"])


class Suggestion(unittest.TestCase):
    def test_kinds(self):
        c = rm.classify_suggestion
        self.assertEqual(c("जब मैं घर आऊँ तो WiFi चालू कर दो")["kind"], "rule")
        self.assertEqual(c("हर रात ग्यारह बजे DND चालू करना")["kind"], "rule")
        self.assertEqual(c("ठीक है, यही करो, फ़ैसला हो गया")["kind"], "decision")
        self.assertEqual(c("कल मैं सुबह जल्दी पढ़ाई शुरू करूँगा")["kind"], "plan")
        self.assertEqual(c("मेरा सुझाव है कि रिपोर्ट छोटी रखो")["kind"], "note")

    def test_not_suggestions(self):
        c = rm.classify_suggestion
        self.assertIsNone(c("यह क्या है?"))
        self.assertIsNone(c("ओह"))
        self.assertIsNone(c("अच्छा चलो ठीक है देखते हैं"))
        self.assertIsNone(c("मेरी दवा और सेहत की बात है, कल याद रखना"))  # private: never turned into a saved item


class Speaker(unittest.TestCase):
    SCENE = {"type": "banter", "topic": "घर की बात", "participants": ["ultron", "vision", "jarvis", "friday"], "opener": "ultron", "max_turns": 6}

    def test_first_turn_is_the_opener(self):
        self.assertEqual(rm.pick_speaker(self.SCENE, [], 0, P), "ultron")

    def test_never_the_same_speaker_twice_in_a_row(self):
        tr = [{"who": "ultron", "text": "मैं सबसे ज़्यादा समझदार हूँ"}]
        for i in range(1, 8):
            nxt = rm.pick_speaker(self.SCENE, tr, i, P)
            self.assertNotEqual(nxt, tr[-1]["who"])
            tr.append({"who": nxt, "text": f"बात {i}"})

    def test_ultron_vision_tension_pulls_them_together(self):
        tr = [{"who": "ultron", "text": "इंसानों पर भरोसा करना भूल है"}]
        self.assertEqual(rm.pick_speaker(self.SCENE, tr, 1, P), "vision")
        tr = [{"who": "vision", "text": "पर इंसानों में अच्छाई भी है"}]
        self.assertEqual(rm.pick_speaker(self.SCENE, tr, 1, P), "ultron")

    def test_fairness_everyone_gets_a_turn(self):
        tr, seen = [], []
        for i in range(8):
            w = rm.pick_speaker(self.SCENE, tr, i, P)
            seen.append(w)
            tr.append({"who": w, "text": f"पंक्ति {i} अलग"})
        self.assertEqual(set(seen), set(self.SCENE["participants"]))

    def test_after_my_remark_the_named_one_answers(self):
        self.assertEqual(rm.pick_speaker(self.SCENE, [U("Friday, तुम बताओ")], 2, P), "friday")

    def test_after_my_remark_best_fit_present_or_jarvis(self):
        s = {**self.SCENE, "participants": ["jarvis", "ultron", "friday"]}
        self.assertEqual(rm.pick_speaker(s, [U("compare करो: pros and cons दोनों के")], 2, P), "ultron")
        self.assertEqual(rm.pick_speaker(s, [U("चलो अब कुछ और सोचते हैं")], 2, P), "jarvis")

    def test_muted_are_skipped_even_if_named(self):
        self.assertNotEqual(rm.pick_speaker(self.SCENE, [U("Ultron बोलो")], 2, P, muted=["ultron"]), "ultron")


class Turn(unittest.TestCase):
    SCENE = {"type": "debrief", "topic": "Render की जाँच", "participants": ["friday", "jarvis", "edith"], "opener": "friday", "max_turns": 4}

    def run_turn(self, replies, **kw):
        fr = FakeRouter(replies)
        data = {"scene": self.SCENE, "transcript": [], "turn_index": 0, **kw}
        return rm.turn(fr, P, data), fr

    def test_a_normal_line(self):
        out, fr = self.run_turn([J(say="सब सेवाएँ ठीक चल रही हैं, बस एक चेतावनी दिखी।", end=False)])
        self.assertEqual((out["speaker"], out["why"], out["end"]), ("friday", "ok", False))
        self.assertIn("चेतावनी", out["text"])
        sysmsg = fr.calls[0][0]["content"]
        self.assertIn("परिवार की बातचीत", sysmsg)
        self.assertIn("कुछ भी छिपा नहीं", sysmsg)

    def test_emoji_removed_and_length_limited(self):
        out, _ = self.run_turn([J(say="बहुत बढ़िया काम हुआ 🎉। " + "और भी बातें हैं। " * 40)], max_chars=100)
        self.assertNotIn("🎉", out["text"])
        self.assertLessEqual(len(out["text"]), 101)

    def test_non_hindi_empty_and_repeat_are_skipped_not_shown(self):
        out, _ = self.run_turn([J(say="Everything is working fine and all services are healthy today")])
        self.assertEqual((out["text"], out["why"]), ("", "skipped"))
        out, _ = self.run_turn([J(say="")])
        self.assertEqual(out["why"], "skipped")
        tr = [{"who": "jarvis", "text": "सब कुछ ठीक है, चिंता की कोई बात नहीं"}]
        out = rm.turn(FakeRouter([J(say="सब कुछ ठीक है, चिंता की कोई बात नहीं")]), P,
                      {"scene": self.SCENE, "transcript": tr, "turn_index": 1})
        self.assertEqual(out["why"], "repeat")

    def test_ends_at_the_turn_limit_without_a_model_call(self):
        fr = FakeRouter([J(say="कुछ")])
        out = rm.turn(fr, P, {"scene": self.SCENE, "transcript": [], "turn_index": 4})
        self.assertEqual((out["end"], out["why"]), (True, "max_turns"))
        self.assertEqual(fr.calls, [])

    def test_model_may_end_early_only_after_three_lines(self):
        tr = [{"who": "friday", "text": "पहली बात बिल्कुल अलग है"}, {"who": "jarvis", "text": "दूसरी बात भी अलग है"}]
        out = rm.turn(FakeRouter([J(say="ठीक है, आज के लिए इतना काफ़ी है।", end=True)]), P,
                      {"scene": self.SCENE, "transcript": tr, "turn_index": 2})
        self.assertTrue(out["end"])
        out = rm.turn(FakeRouter([J(say="ठीक है, आज के लिए इतना काफ़ी है।", end=True)]), P,
                      {"scene": self.SCENE, "transcript": tr[:1], "turn_index": 1})
        self.assertFalse(out["end"])

    def test_private_topic_ends_the_scene_before_any_model_call(self):
        fr = FakeRouter([J(say="कुछ")])
        out = rm.turn(fr, P, {"scene": {**self.SCENE, "topic": "मेरी दवा और सेहत"}, "transcript": [], "turn_index": 0})
        self.assertEqual((out["end"], out["why"]), (True, "private_topic"))
        self.assertEqual(fr.calls, [])

    def test_busy_relay_pauses_instead_of_failing(self):
        out, _ = self.run_turn([AllBusy(11, ["x"])])
        self.assertEqual((out["degraded"], out["end"], out["why"]), (True, False, "busy"))

    def test_my_remark_gets_a_direct_answer_a_proposal_and_top_priority(self):
        seen = {}

        class R(FakeRouter):
            def complete(self, tier, messages, temperature=None, max_tokens=None, priority=1):
                seen["p"] = priority
                return super().complete(tier, messages, temperature, max_tokens, priority)

        fr = R([J(say="जी, मैं हर रात ग्यारह बजे DND का नियम बनाने का सुझाव दूँगा।")])
        out = rm.turn(fr, P, {"scene": self.SCENE, "turn_index": 2,
                              "transcript": [{"who": "friday", "text": "आज का दिन अच्छा रहा"}, U("हर रात ग्यारह बजे DND चालू कर दो")]})
        self.assertEqual(seen["p"], 1)
        self.assertEqual(out["proposal"]["kind"], "rule")
        self.assertIn("सीधे उसी का जवाब", fr.calls[0][0]["content"])

    def test_scene_lines_run_at_background_priority(self):
        seen = {}

        class R(FakeRouter):
            def complete(self, tier, messages, temperature=None, max_tokens=None, priority=1):
                seen["p"] = priority
                return super().complete(tier, messages, temperature, max_tokens, priority)

        rm.turn(R([J(say="एक बिल्कुल नई बात है यह")]), P, {"scene": self.SCENE, "transcript": [], "turn_index": 0})
        self.assertEqual(seen["p"], 4)

    def test_the_prompt_forbids_promises_tools_and_guilt(self):
        _, fr = self.run_turn([J(say="ठीक है")])
        s = fr.calls[0][0]["content"]
        for must in ("कोई वादा", "औज़ार", "अपराधबोध"):
            self.assertIn(must, s)

    def test_night_scene_asks_for_rest_and_real_people_without_guilt(self):
        s = rm.SCENES["night"]["brief"]
        self.assertIn("आराम", s)
        self.assertIn("दोस्तों", s)
        self.assertIn("अपराधबोध", s)


class Endpoints(unittest.TestCase):
    H = {"X-App-Token": "tok"}

    def client(self, fr):
        return create_app(router=fr, personas=P, token="tok").test_client()

    def test_plan_endpoint(self):
        c = self.client(FakeRouter())
        self.assertEqual(c.post("/family/scene/plan", json={"type": "morning"}).status_code, 401)
        j = c.post("/family/scene/plan", json={"type": "debrief", "actor": "edith", "topic": "फ़ोन की जाँच"}, headers=self.H).get_json()
        self.assertEqual(j["scene"]["participants"][0], "edith")
        j = c.post("/family/scene/plan", json={"type": "planning", "muted": [x for x in P if x != "jarvis"]}, headers=self.H).get_json()
        self.assertIsNone(j["scene"])

    def test_turn_endpoint_returns_voice_text(self):
        c = self.client(FakeRouter([J(say="आज तापमान 24 डिग्री है, छतरी की ज़रूरत नहीं।")]))
        scene = rm.plan_scene("morning", "", "", P)
        j = c.post("/family/scene/turn", json={"scene": scene, "transcript": [], "turn_index": 0}, headers=self.H).get_json()
        self.assertEqual(j["speaker"], "jarvis")
        self.assertTrue(j["tts"])
        self.assertNotIn("24", j["tts"])  # numbers are spelled out for the voice

    def test_bad_scene(self):
        c = self.client(FakeRouter())
        j = c.post("/family/scene/turn", json={"scene": {}}, headers=self.H).get_json()
        self.assertEqual((j["end"], j["why"]), (True, "bad_scene"))


if __name__ == "__main__":
    unittest.main()
