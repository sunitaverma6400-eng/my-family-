import base64
import json
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import speech  # noqa: E402
import tts_prep as T  # noqa: E402
from app import create_app  # noqa: E402
from router import AllBusy, Result, Router  # noqa: E402
from test_m10 import PERSONAS, FakeRouter  # noqa: E402

H = {"X-App-Token": "tok"}


class SpokenHindi(unittest.TestCase):
    def test_number_table_is_complete_and_correct(self):
        self.assertEqual(len(T.ONES), 100)
        self.assertEqual(len(set(T.ONES)), 100)  # no accidental duplicates
        for n, w in {0: "शून्य", 7: "सात", 14: "चौदह", 21: "इक्कीस", 33: "तैंतीस", 45: "पैंतालीस", 56: "छप्पन", 69: "उनहत्तर",
                     75: "पचहत्तर", 88: "अट्ठासी", 99: "निन्यानवे"}.items():
            self.assertEqual(T.number_words(n), w)

    def test_big_numbers(self):
        self.assertEqual(T.number_words(100), "एक सौ")
        self.assertEqual(T.number_words(101), "एक सौ एक")
        self.assertEqual(T.number_words(1000), "एक हज़ार")
        self.assertEqual(T.number_words(1234), "एक हज़ार दो सौ चौंतीस")
        self.assertEqual(T.number_words(100000), "एक लाख")
        self.assertEqual(T.number_words(2026), "दो हज़ार छब्बीस")
        self.assertEqual(T.number_words(12_345_678), "एक करोड़ तेईस लाख पैंतालीस हज़ार छह सौ अठहत्तर")

    def test_sentences(self):
        self.assertEqual(T.prepare("आज 24 डिग्री है, 45% बैटरी बची है।"), "आज चौबीस डिग्री है, पैंतालीस प्रतिशत बैटरी बची है।")
        self.assertEqual(T.prepare("मीटिंग 6:30 pm पर"), "मीटिंग शाम छह बजकर तीस मिनट पर")
        self.assertEqual(T.prepare("अलार्म 6:00 am"), "अलार्म सुबह छह बजे")
        self.assertEqual(T.prepare("12/11/2026 को"), "बारह नवंबर दो हज़ार छब्बीस को")
        self.assertEqual(T.prepare("₹1,250 और 3.5 GB"), "एक हज़ार दो सौ पचास रुपये और तीन दशमलव पाँच जीबी")
        self.assertEqual(T.prepare("100, 101, 99"), "एक सौ, एक सौ एक, निन्यानवे")
        self.assertEqual(T.prepare("तापमान 24.5°C है"), "तापमान चौबीस दशमलव पाँच डिग्री सेल्सियस है")

    def test_phone_numbers_are_read_digit_by_digit(self):
        self.assertEqual(T.prepare("9876543210"), "नौ आठ सात छह पाँच चार तीन दो एक शून्य")

    def test_markdown_links_emoji_and_names(self):
        out = T.prepare("**ज़रूरी** 😀 देखिए https://x.y/z E.D.I.T.H. और Jarvis ने कहा")
        self.assertEqual(out, "ज़रूरी देखिए लिंक एडिथ और जार्विस ने कहा")

    def test_english_words_stay(self):
        self.assertEqual(T.prepare("Chrome में Render खोलो"), "Chrome में Render खोलो")

    def test_nothing_crashes_on_odd_input(self):
        for s in ("", None, "99:99", "32/13/2026", "1" * 40, "%", "₹", "..."):
            T.prepare(s)


class FakeResp:
    def __init__(self, status=200, body=None, headers=None):
        self.status_code, self._b, self.headers, self.text = status, body, headers or {}, "x"

    def json(self):
        return self._b


CFG = {"request": {"timeout_s": 5, "max_attempts_per_provider": 3, "max_attempts_total": 8, "temperature": 0.7, "max_tokens": 100},
       "breaker": {"threshold": 6, "open_s": 60}, "reserve": {}, "tiers": {"fast": []}, "characters": {},
       "stt": {"groq_model": "wh", "gemini_model": "gm", "timeout_s": 5},
       "tts": {"model": "tm", "voices": {"jarvis": "Charon"}, "styles": {"jarvis": "Say it calmly"}}}


def make(script, env=None):
    seen = []

    def tr(url, headers=None, json=None, timeout=None, files=None, data=None, **kw):
        seen.append({"url": url, "headers": headers, "json": json, "files": files, "data": data})
        return script(url, headers, json, files, data)

    return Router(CFG, env=env or {"GROQ_KEYS": '["gk1111","gk2222"]', "GEMINI_KEYS": '["ge1111"]'}, transport=tr), seen


WAV = b"RIFF" + b"\0" * 40000


class RouterSpeech(unittest.TestCase):
    def test_groq_whisper_request_shape(self):
        r, seen = make(lambda u, h, j, f, d: FakeResp(200, {"text": " फ्राइडे क्रोम खोलो "}))
        text, prov, model = r.transcribe(WAV, language="hi", prompt="Render, Chrome")
        self.assertEqual((text, prov, model), ("फ्राइडे क्रोम खोलो", "groq", "wh"))
        s = seen[0]
        self.assertIn("audio/transcriptions", s["url"])
        self.assertEqual(s["data"]["language"], "hi")
        self.assertEqual(s["data"]["prompt"], "Render, Chrome")
        self.assertEqual(s["files"]["file"][1], WAV)

    def test_auto_language_sends_no_hint(self):
        r, seen = make(lambda u, h, j, f, d: FakeResp(200, {"text": "ok"}))
        r.transcribe(WAV, language="auto")
        self.assertNotIn("language", seen[0]["data"])

    def test_key_rotation_on_429(self):
        r, seen = make(lambda u, h, j, f, d: FakeResp(429, None, {"retry-after": "20"}) if h["Authorization"].endswith("gk1111") else FakeResp(200, {"text": "ठीक"}))
        self.assertEqual(r.transcribe(WAV)[0], "ठीक")
        self.assertNotEqual(seen[0]["headers"]["Authorization"], seen[1]["headers"]["Authorization"])

    def test_falls_back_to_gemini_audio(self):
        def script(u, h, j, f, d):
            if "groq" in u:
                return FakeResp(500)
            return FakeResp(200, {"candidates": [{"content": {"parts": [{"text": "जार्विस अलार्म लगाओ"}]}}]})
        r, seen = make(script)
        text, prov, _ = r.transcribe(WAV)
        self.assertEqual((text, prov), ("जार्विस अलार्म लगाओ", "gemini"))
        gem = [s for s in seen if "generativelanguage" in s["url"]][0]
        self.assertEqual(gem["json"]["contents"][0]["parts"][1]["inlineData"]["mimeType"], "audio/wav")

    def test_everything_down_raises_busy(self):
        r, _ = make(lambda u, h, j, f, d: FakeResp(500))
        with self.assertRaises(AllBusy):
            r.transcribe(WAV)

    def test_tts_returns_audio_and_rate(self):
        body = {"candidates": [{"content": {"parts": [{"inlineData": {"mimeType": "audio/L16;codec=pcm;rate=24000", "data": "QUJD" * 60}}]}}]}
        r, seen = make(lambda u, h, j, f, d: FakeResp(200, body))
        audio, rate = r.tts("नमस्ते सर", "Charon", "Say it calmly")
        self.assertEqual(rate, 24000)
        self.assertEqual(len(audio), 240)
        req = seen[0]["json"]
        self.assertEqual(req["generationConfig"]["speechConfig"]["voiceConfig"]["prebuiltVoiceConfig"]["voiceName"], "Charon")
        self.assertTrue(req["contents"][0]["parts"][0]["text"].startswith("Say it calmly: "))
        self.assertEqual(req["generationConfig"]["responseModalities"], ["AUDIO"])

    def test_tts_failures(self):
        r, _ = make(lambda u, h, j, f, d: FakeResp(200, {"candidates": [{"content": {"parts": [{"inlineData": {"data": "x"}}]}}]}))
        with self.assertRaises(AllBusy):
            r.tts("x", "Charon")
        r2, _ = make(lambda u, h, j, f, d: FakeResp(403), env={"GEMINI_KEYS": '["ge1111"]'})
        with self.assertRaises(AllBusy):
            r2.tts("x", "Charon")


class SpeechEndpoints(unittest.TestCase):
    def client(self, fr):
        return create_app(router=fr, personas=PERSONAS, token="tok").test_client()

    class STT(FakeRouter):
        def __init__(self, text="जार्विस अलार्म", busy=False):
            super().__init__()
            self.text, self.busy, self.args = text, busy, None
            self.cfg = {"tts": {"voices": {"jarvis": "Charon"}, "styles": {"jarvis": "Say it calmly"}}}

        def transcribe(self, audio, mime="audio/wav", language="hi", prompt="", priority=1):
            self.args = (len(audio), mime, language, prompt)
            if self.busy:
                raise AllBusy(5, ["x"])
            return self.text, "groq", "wh"

        def tts(self, text, voice, style="", priority=1):
            self.args = (text, voice, style)
            if self.busy:
                raise AllBusy(5, ["x"])
            return "QUJD" * 60, 24000

    def wav(self, n=40000):
        return base64.b64encode(b"R" * n).decode()

    def test_stt_ok_with_vocabulary(self):
        fr = self.STT()
        r = self.client(fr).post("/stt", json={"audio_b64": self.wav(), "language": "hi", "vocab": ["Render", "Rahul"]}, headers=H).get_json()
        self.assertEqual(r["text"], "जार्विस अलार्म")
        self.assertEqual(fr.args[2:], ("hi", "Render, Rahul"))

    def test_stt_validation_and_auth(self):
        c = self.client(self.STT())
        self.assertEqual(c.post("/stt", json={"audio_b64": self.wav()}).status_code, 401)
        self.assertEqual(c.post("/stt", json={"audio_b64": "!!!not base64"}, headers=H).status_code, 400)
        self.assertEqual(c.post("/stt", json={"audio_b64": self.wav(100)}, headers=H).status_code, 400)
        self.assertEqual(c.post("/stt", json={"audio_b64": self.wav(3_100_000)}, headers=H).status_code, 400)

    def test_stt_busy_is_quiet_and_hallucination_dropped(self):
        self.assertTrue(self.client(self.STT(busy=True)).post("/stt", json={"audio_b64": self.wav()}, headers=H).get_json()["degraded"])
        short = base64.b64encode(b"R" * 30000).decode()  # under 1 s
        self.assertEqual(self.client(self.STT(text="Thank you.")).post("/stt", json={"audio_b64": short}, headers=H).get_json()["text"], "")
        self.assertEqual(speech.clean_transcript("Thank you.", 8.0), "Thank you.")  # a real long "thank you" is kept

    def test_tts_prepares_text_and_picks_voice(self):
        fr = self.STT()
        r = self.client(fr).post("/tts", json={"character": "jarvis", "text": "आज 24 डिग्री है 😀"}, headers=H).get_json()
        self.assertFalse(r["degraded"])
        self.assertEqual(r["sample_rate"], 24000)
        self.assertEqual(fr.args, ("आज चौबीस डिग्री है", "Charon", "Say it calmly"))
        c = self.client(fr)
        self.assertEqual(c.post("/tts", json={"character": "nobody", "text": "x"}, headers=H).status_code, 404)
        self.assertEqual(c.post("/tts", json={"character": "jarvis", "text": " "}, headers=H).status_code, 400)
        self.assertTrue(self.client(self.STT(busy=True)).post("/tts", json={"character": "jarvis", "text": "x"}, headers=H).get_json()["degraded"])

    def test_chat_reply_carries_a_speakable_version(self):
        fr = FakeRouter(["सर, बैटरी 45% बची है और 6:30 pm पर अलार्म है।"])
        r = self.client(fr).post("/chat", json={"character": "jarvis", "message": "बैटरी?"}, headers=H).get_json()
        self.assertIn("45%", r["speech"])
        self.assertEqual(r["tts"], "सर, बैटरी पैंतालीस प्रतिशत बची है और शाम छह बजकर तीस मिनट पर अलार्म है।")

    def test_english_reply_is_not_forced_into_hindi_words(self):
        fr = FakeRouter(["Battery is at 45% sir."])
        r = self.client(fr).post("/chat", json={"character": "jarvis", "message": "battery?", "language": "en"}, headers=H).get_json()
        self.assertEqual(r["tts"], "Battery is at 45% sir.")


if __name__ == "__main__":
    unittest.main()
