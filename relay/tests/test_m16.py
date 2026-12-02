import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import dynamics as dyn  # noqa: E402
import room as rm  # noqa: E402
from app import create_app  # noqa: E402
from prompting import load_personas  # noqa: E402
from tests.test_m10 import FakeRouter, J  # noqa: E402

P = load_personas()


def U(t):
    return {"who": "user", "text": t}


def L(who, t):
    return {"who": who, "text": t}


class Offsets(unittest.TestCase):
    def test_only_real_pairs_finite_numbers_and_clamped(self):
        out = dyn.sanitize_offsets({"ultron>vision": 0.9, "vision>ultron": -5, "ultron>nobody": 0.1, "bad": 0.1, "jarvis>vision": "x",
                                    "jarvis>friday": float("nan"), "karen>friday": float("inf"), 7: 1})
        self.assertEqual(out, {"ultron>vision": 0.4, "vision>ultron": -0.4})
        self.assertEqual(dyn.sanitize_offsets("nonsense"), {})
        self.assertEqual(dyn.sanitize_offsets(None), {})

    def test_tension_is_start_plus_drift_kept_in_range(self):
        self.assertAlmostEqual(dyn.tension("ultron", "vision"), 0.6)
        self.assertAlmostEqual(dyn.tension("ultron", "vision", {"ultron>vision": 0.3}), 0.9)
        self.assertEqual(dyn.tension("ultron", "vision", {"ultron>vision": 0.4}), 1.0)
        self.assertEqual(dyn.tension("jarvis", "friday", {"jarvis>friday": -0.4}), 0.0)
        self.assertEqual(dyn.tension("nobody", "vision"), 0.0)

    def test_live_pair_does_not_change_the_loaded_relationships(self):
        q = dyn.live_pair("ultron", "vision", {"ultron>vision": 0.2})
        self.assertAlmostEqual(q["tension"], 0.8)
        self.assertEqual(q["address"], "मेरे बेटे")
        self.assertAlmostEqual(dyn.tension("ultron", "vision"), 0.6)
        self.assertIsNone(dyn.live_pair("karen", "vision"))

    def test_moods_are_sanitised(self):
        self.assertEqual(dyn.sanitize_moods({"ultron": -3, "vision": "0.4", "x": "bad"}), {"ultron": -1.0, "vision": 0.4})


class Siding(unittest.TestCase):
    def test_who_i_agree_with(self):
        s = dyn.siding
        self.assertEqual(s("Vision सही है"), "vision")
        self.assertEqual(s("विज़न की बात सही है"), "vision")
        self.assertEqual(s("Ultron ग़लत है"), "vision")
        self.assertEqual(s("Ultron सही है"), "ultron")
        self.assertEqual(s("विजन ग़लत है, अल्ट्रॉन की बात ठीक है"), "ultron")
        self.assertEqual(s("vision ki baat sahi hai"), "vision")

    def test_negation_flips_it(self):
        self.assertEqual(dyn.siding("Vision सही नहीं है"), "ultron")
        self.assertEqual(dyn.siding("Ultron सही नहीं है"), "vision")

    def test_no_side_when_unclear_or_even(self):
        self.assertIsNone(dyn.siding("ठीक है"))
        self.assertIsNone(dyn.siding("मैं सोचता हूँ"))
        self.assertIsNone(dyn.siding(""))
        self.assertIsNone(dyn.siding("Vision सही है और Ultron भी सही है"))


class LowAndSoft(unittest.TestCase):
    def test_tired_words(self):
        for t in ("मैं बहुत थका हुआ हूँ", "आज बड़ा तनाव है", "I am so tired", "नींद आ रही है", "मन उदास है"):
            self.assertTrue(dyn.seems_low(t), t)
        for t in ("आज का मौसम कैसा है", "Render चेक करो", ""):
            self.assertFalse(dyn.seems_low(t), t)

    def test_soft_from_phone_flag_or_my_own_lines(self):
        self.assertTrue(dyn.is_soft({"soft": True}, []))
        self.assertFalse(dyn.is_soft({}, [U("कल की योजना बताओ")]))
        self.assertTrue(dyn.is_soft({}, [U("कल की योजना बताओ"), L("jarvis", "ठीक है"), U("बहुत थक गया हूँ यार")]))
        self.assertFalse(dyn.is_soft({}, [L("jarvis", "तुम थक गए होगे")]))  # only MY words count


class DebatePlan(unittest.TestCase):
    def test_cast_opener_and_turns(self):
        s = rm.plan_scene("debate", "क्या मैं नौकरी बदल दूँ?", "", P)
        self.assertEqual(s["participants"], ["ultron", "vision", "jarvis"])
        self.assertEqual((s["opener"], s["max_turns"], s["type"], s["soft"]), ("ultron", 3, "debate", False))

    def test_a_heated_relationship_gets_a_fourth_turn_for_jarvis(self):
        s = rm.plan_scene("debate", "", "", P, offsets={"ultron>vision": 0.2})
        self.assertEqual(s["max_turns"], 4)

    def test_soft_mode_turns_the_debate_into_a_calm_talk(self):
        s = rm.plan_scene("debate", "", "", P, soft=True)
        self.assertEqual(s["participants"], ["vision", "jarvis"])
        self.assertEqual(s["opener"], "vision")
        self.assertIn("शांत", s["label"])
        self.assertTrue(s["soft"])

    def test_needs_both_of_them_unless_soft(self):
        self.assertIsNone(rm.plan_scene("debate", "", "", P, muted=["ultron"]))
        self.assertIsNone(rm.plan_scene("debate", "", "", P, muted=["vision"]))
        self.assertIsNotNone(rm.plan_scene("debate", "", "", P, muted=["ultron"], soft=True))
        self.assertIsNone(rm.plan_scene("debate", "", "", P, muted=["jarvis"], soft=True))

    def test_soft_keeps_ultron_out_of_other_scenes_unless_he_did_the_work(self):
        for i in range(10):
            s = rm.plan_scene("banter", "", "", P, soft=True, seed_text=str(i))
            self.assertNotIn("ultron", s["participants"])
        self.assertNotIn("ultron", rm.plan_scene("planning", "", "", P, soft=True)["participants"])
        self.assertIn("ultron", rm.plan_scene("debrief", "", "ultron", P, soft=True)["participants"])
        self.assertIn("ultron", rm.plan_scene("planning", "", "", P)["participants"])


class DebateSpeakers(unittest.TestCase):
    SC = rm.plan_scene("debate", "", "", P, offsets={"ultron>vision": 0.2})

    def test_ultron_vision_ultron_then_jarvis_steps_in(self):
        tr = []
        order = []
        for i in range(4):
            who = rm.pick_speaker(self.SC, tr, i, P)
            order.append(who)
            tr.append(L(who, "बात %d" % i))
        self.assertEqual(order, ["ultron", "vision", "ultron", "jarvis"])

    def test_soft_is_vision_and_jarvis_only(self):
        sc = rm.plan_scene("debate", "", "", P, soft=True)
        tr = []
        order = []
        for i in range(4):
            who = rm.pick_speaker(sc, tr, i, P, soft=True)
            order.append(who)
            tr.append(L(who, "बात %d" % i))
        self.assertEqual(order, ["vision", "jarvis", "vision", "jarvis"])

    def test_when_i_take_a_side_the_other_one_answers(self):
        tr = [L("ultron", "पहली बात"), L("vision", "दूसरी बात"), U("Vision सही है")]
        self.assertEqual(rm.pick_speaker(self.SC, tr, 3, P), "ultron")
        tr = [L("ultron", "पहली बात"), L("vision", "दूसरी बात"), U("Ultron सही है")]
        self.assertEqual(rm.pick_speaker(self.SC, tr, 3, P), "vision")

    def test_naming_someone_still_works_and_nobody_repeats_themselves(self):
        tr = [L("ultron", "पहली बात"), U("Jarvis, तुम क्या सोचते हो?")]
        self.assertEqual(rm.pick_speaker(self.SC, tr, 2, P), "jarvis")
        tr = [L("ultron", "पहली बात"), L("vision", "दूसरी बात"), U("हम्म"), L("ultron", "तीसरी बात")]
        self.assertNotEqual(rm.pick_speaker(self.SC, tr, 2, P), "ultron")


class DebateTurns(unittest.TestCase):
    def run_turn(self, scene, transcript, idx, replies, **kw):
        fr = FakeRouter(replies)
        out = rm.turn(fr, P, {"scene": scene, "transcript": transcript, "turn_index": idx, **kw})
        return out, (fr.calls[0][0]["content"] if fr.calls else "")

    def scene(self, **kw):
        return rm.plan_scene("debate", "फ़ैसला: नौकरी बदलूँ या नहीं", "", P, **kw)

    def test_ultron_opens_with_the_debate_brief_and_current_tension(self):
        out, sysmsg = self.run_turn(self.scene(), [], 0, [J(say="मेरे बेटे, यह फ़ैसला आँकड़ों से होता है, भावनाओं से नहीं।")])
        self.assertEqual((out["speaker"], out["why"], out["deltas"], out["event"]), ("ultron", "ok", [], ""))
        self.assertIn("आपसी बहस", sysmsg)
        self.assertIn("मेरे बेटे", sysmsg)

    def test_the_tension_in_the_prompt_is_the_live_one(self):
        tr = [L("ultron", "मेरे बेटे, तुम फिर इंसानों की तरफ़ से बोल रहे हो।")]
        _, hot = self.run_turn(self.scene(), tr, 1, [J(say="Father, शायद मैं ग़लत हूँ, पर एक बात समझी है।")], offsets={"vision>ultron": 0.3, "ultron>vision": 0.3})
        self.assertIn("गरम", hot)
        _, calm = self.run_turn(self.scene(), tr, 1, [J(say="Father, शायद मैं ग़लत हूँ, पर एक बात समझी है।")], offsets={"vision>ultron": -0.4})
        self.assertNotIn("गरम", calm)

    def test_an_exchange_raises_tension_both_ways(self):
        tr = [L("ultron", "मेरे बेटे, तुम फिर वही ग़लती कर रहे हो।")]
        out, _ = self.run_turn(self.scene(), tr, 1, [J(say="Father, समझदार होना और सही होना अलग बातें हैं।")])
        self.assertEqual(out["speaker"], "vision")
        self.assertEqual(out["event"], "argument")
        self.assertEqual({d["pair"] for d in out["deltas"]}, {"ultron>vision", "vision>ultron"})
        self.assertTrue(all(d["delta"] > 0 for d in out["deltas"]))

    def test_jarvis_steps_in_and_cools_it_down(self):
        sc = self.scene(offsets={"ultron>vision": 0.2})
        tr = [L("ultron", "पहली बात बिलकुल अलग है"), L("vision", "दूसरी बात भी अलग है"), L("ultron", "तीसरी बात और भी अलग है")]
        out, sysmsg = self.run_turn(sc, tr, 3, [J(say="बस करो दोनों, फ़ैसला तो उपयोगकर्ता का है।")], offsets={"ultron>vision": 0.2})
        self.assertEqual((out["speaker"], out["event"]), ("jarvis", "jarvis_calmed"))
        self.assertIn("बड़े भाई की तरह दोनों को शांत करो", sysmsg)
        self.assertTrue(all(d["delta"] < 0 for d in out["deltas"]))
        self.assertTrue(out["end"])

    def test_ultron_concedes_grudgingly_when_i_say_vision_is_right(self):
        sc = {**self.scene(), "max_turns": 6}  # the phone allows 3 more lines when I cut in
        tr = [L("ultron", "पहली बात बिलकुल अलग है"), L("vision", "दूसरी बात भी अलग है"), U("Vision सही है")]
        out, sysmsg = self.run_turn(sc, tr, 3, [J(say="ठीक है। इस बार तुम्हारा तरीक़ा काम कर गया। इस बार।")])
        self.assertEqual((out["speaker"], out["event"]), ("ultron", "vision_right"))
        self.assertIn("इस बार", sysmsg)
        d = {x["pair"]: x["delta"] for x in out["deltas"]}
        self.assertLess(d["ultron>vision"], 0)
        self.assertLess(d["vision>ultron"], 0)

    def test_vision_is_gracious_when_ultron_is_right(self):
        tr = [L("ultron", "पहली बात बिलकुल अलग है"), U("Ultron सही है")]
        out, sysmsg = self.run_turn(self.scene(), tr, 2, [J(say="शायद आप सही हैं, Father।")])
        self.assertEqual((out["speaker"], out["event"]), ("vision", "ultron_right"))
        self.assertIn("बिना घमंड", sysmsg)

    def test_soft_debate_has_no_ultron_and_no_arguing(self):
        sc = self.scene(soft=True)
        out, sysmsg = self.run_turn(sc, [], 0, [J(say="आज थोड़ा रुककर सोचते हैं, कोई जल्दी नहीं है।")], soft=True)
        self.assertEqual(out["speaker"], "vision")
        self.assertIn("कोई बहस नहीं", sysmsg)
        self.assertNotIn("आपसी बहस है; उपयोगकर्ता सब", sysmsg)
        self.assertEqual(out["event"], "")  # the first calm line changes nothing
        tr = [L("vision", "आज थोड़ा रुककर सोचते हैं, कोई जल्दी नहीं है।")]
        out2, _ = self.run_turn(sc, tr, 1, [J(say="हाँ, पहले थोड़ा आराम कर लीजिए।")], soft=True)
        self.assertEqual(out2["speaker"], "jarvis")
        self.assertTrue(all(d["delta"] < 0 for d in out2["deltas"]))

    def test_soft_is_also_noticed_from_my_own_words(self):
        sc = self.scene()
        tr = [U("मैं बहुत थका हुआ हूँ, समझ नहीं आ रहा क्या करूँ")]
        out, sysmsg = self.run_turn(sc, tr, 1, [J(say="आज के लिए इतना काफ़ी है, आराम कीजिए।")])
        self.assertIn("कोई बहस नहीं", sysmsg)

    def test_non_debate_scenes_only_get_a_gentle_line_in_soft_mode(self):
        sc = {"type": "banter", "topic": "घर की बात", "participants": ["friday", "vision", "jarvis"], "opener": "friday", "max_turns": 4}
        out, sysmsg = self.run_turn(sc, [], 0, [J(say="आज घर में बड़ी शांति है, कितना अच्छा लग रहा है।")], soft=True)
        self.assertIn("नोक-झोंक और ताने बंद", sysmsg)
        self.assertEqual(out["deltas"], [])
        _, plain = self.run_turn(sc, [], 0, [J(say="आज घर में बड़ी शांति है, कितना अच्छा लग रहा है।")])
        self.assertNotIn("नोक-झोंक और ताने बंद", plain)

    def test_a_scenes_mood_colours_the_speakers_words(self):
        sc = {"type": "banter", "topic": "घर की बात", "participants": ["ultron", "jarvis"], "opener": "ultron", "max_turns": 4}
        _, sysmsg = self.run_turn(sc, [], 0, [J(say="आज किसी ने मेरी बात ही नहीं सुनी, कमाल है।")], moods={"ultron": -0.7, "jarvis": 0.9})
        self.assertIn("उदास या उखड़ा", sysmsg)
        _, other = self.run_turn(sc, [], 0, [J(say="आज किसी ने मेरी बात ही नहीं सुनी, कमाल है।")], moods={"jarvis": 0.9})
        self.assertNotIn("उदास या उखड़ा", other)

    def test_private_topics_still_stop_a_debate(self):
        sc = self.scene()
        sc["topic"] = "मेरी दवा और सेहत का फ़ैसला"
        out, _ = self.run_turn(sc, [], 0, [J(say="कुछ")])
        self.assertEqual((out["end"], out["why"]), (True, "private_topic"))


class LittleRobots(unittest.TestCase):
    def sc(self, topic, actor="dume"):
        return {"type": "debrief", "topic": topic, "participants": ["dume", "ultron", "edith", "vision"], "opener": actor, "actor": actor, "max_turns": 4}

    def test_outcome_markers(self):
        self.assertEqual(dyn.task_outcome("काम: फ़ाइलें साफ़ करो (पूरा नहीं हुआ)"), "failed")
        self.assertEqual(dyn.task_outcome("काम: फ़ाइलें साफ़ करो (पूरा हुआ)"), "ok")
        self.assertIsNone(dyn.task_outcome("योजना"))

    def test_a_failure_gets_a_gentle_scolding_from_the_elders_and_comfort_from_the_kind(self):
        sc = self.sc("काम: cache साफ़ करो (पूरा नहीं हुआ)")
        self.assertIn("हल्की डाँट", dyn.little_robot_hint("ultron", sc, P))
        self.assertIn("हल्की डाँट", dyn.little_robot_hint("edith", sc, P))
        self.assertIn("हौसला", dyn.little_robot_hint("vision", sc, P))
        self.assertNotIn("डाँट", dyn.little_robot_hint("vision", sc, P))
        self.assertIn("शर्मिंदा", dyn.little_robot_hint("dume", sc, P))

    def test_forgiven_after_a_mistake_and_plain_praise_otherwise(self):
        sc = self.sc("काम: cache साफ़ करो (पूरा हुआ) — पिछली ग़लती के बाद इस बार सही")
        self.assertIn("माफ़", dyn.little_robot_hint("ultron", sc, P))
        self.assertIn("शाबाशी", dyn.little_robot_hint("ultron", sc, P))
        sc = self.sc("काम: cache साफ़ करो (पूरा हुआ)")
        self.assertIn("शाबाशी", dyn.little_robot_hint("ultron", sc, P))
        self.assertNotIn("माफ़", dyn.little_robot_hint("ultron", sc, P))

    def test_nothing_for_other_actors(self):
        sc = self.sc("काम: Render जाँचो (पूरा नहीं हुआ)", actor="friday")
        self.assertEqual(dyn.little_robot_hint("ultron", sc, P), "")

    def test_it_reaches_the_prompt(self):
        fr = FakeRouter([J(say="फिर वही गड़बड़, Dum-E! अगली बार ध्यान से करना।")])
        sc = self.sc("काम: cache साफ़ करो (पूरा नहीं हुआ)")
        out = rm.turn(fr, P, {"scene": sc, "transcript": [L("dume", "बीप… गड़बड़ हो गई")], "turn_index": 1})
        self.assertEqual(out["why"], "ok")
        self.assertIn("हल्की डाँट", fr.calls[0][0]["content"])


class DebateTopic(unittest.TestCase):
    def test_decisions_and_values_questions(self):
        for t in ("क्या मैं नौकरी बदलने का फ़ैसला करूँ?", "should I buy this phone", "इंसान और मशीन में सही या ग़लत कौन तय करे"):
            self.assertTrue(dyn.is_debate_topic(t), t)
        for t in ("आज का मौसम", "अलार्म लगाओ", ""):
            self.assertFalse(dyn.is_debate_topic(t), t)


class Endpoints(unittest.TestCase):
    H = {"X-App-Token": "tok"}

    def client(self, fr):
        return create_app(router=fr, personas=P, token="tok").test_client()

    def test_plan_endpoint_understands_offsets_and_soft(self):
        c = self.client(FakeRouter())
        j = c.post("/family/scene/plan", json={"type": "debate", "offsets": {"ultron>vision": 0.2}}, headers=self.H).get_json()
        self.assertEqual((j["scene"]["max_turns"], j["scene"]["opener"]), (4, "ultron"))
        j = c.post("/family/scene/plan", json={"type": "debate", "soft": True}, headers=self.H).get_json()
        self.assertEqual(j["scene"]["participants"], ["vision", "jarvis"])
        j = c.post("/family/scene/plan", json={"type": "debate", "offsets": "junk"}, headers=self.H).get_json()
        self.assertEqual(j["scene"]["max_turns"], 3)

    def test_turn_endpoint_returns_deltas_and_survives_junk_fields(self):
        c = self.client(FakeRouter([J(say="Father, समझदार होना और सही होना अलग बातें हैं।")]))
        sc = rm.plan_scene("debate", "", "", P)
        body = {"scene": sc, "transcript": [L("ultron", "मेरे बेटे, फिर वही ग़लती कर रहे हो।")], "turn_index": 1,
                "offsets": {"ultron>vision": "abc", "vision>ultron": 9}, "moods": ["x"], "soft": 0}
        j = c.post("/family/scene/turn", json=body, headers=self.H).get_json()
        self.assertEqual((j["speaker"], j["event"]), ("vision", "argument"))
        self.assertEqual(len(j["deltas"]), 2)


if __name__ == "__main__":
    unittest.main()
