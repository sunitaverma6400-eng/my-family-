"""M16: family dynamics. Live tension between characters, the Ultron-Vision debate, soft mode, scolding and forgiving Dum-E and U.

Everything here only colours WORDS. What a character may do is decided by tools.json and by the phone's own code, never by
tension, mood or relationships. The relay stays stateless: the phone stores how each relationship has drifted away from its
starting value (an "offset") and sends it with every scene request; the relay answers with small `deltas` that the phone
applies and lets fade back to normal over a day or so.
"""
import re

import household as hh

OFFSET_LIMIT = 0.4          # how far a relationship may drift from its starting value, either way
DEBATE_TURNS = 3            # Ultron, Vision, Ultron: the two answer each other 2-3 times, then it stops (or I step in)
DEBATE_TURNS_HOT = 4        # when it is already heated, Jarvis steps in as the fourth voice
HOT = 0.75
RISE_PER_EXCHANGE = 0.04
CALM_BY_JARVIS = -0.10
CONCEDE = (-0.12, -0.08)    # ultron>vision, vision>ultron when Vision turns out right
SOFT_EASE = -0.03


def _clamp(x, lo, hi):
    return max(lo, min(hi, x))


def _known_pairs():
    return {(p["from"], p["to"]) for p in hh.REL["pairs"]}


def sanitize_offsets(raw):
    """{'ultron>vision': 0.12} -> only real pairs, finite numbers, within +-OFFSET_LIMIT. Anything else is dropped."""
    out = {}
    if not isinstance(raw, dict):
        return out
    known = _known_pairs()
    for k, v in raw.items():
        if not isinstance(k, str) or ">" not in k:
            continue
        a, b = k.split(">", 1)
        if (a, b) not in known:
            continue
        try:
            f = float(v)
        except (TypeError, ValueError):
            continue
        if f != f or f in (float("inf"), float("-inf")):
            continue
        out[f"{a}>{b}"] = _clamp(f, -OFFSET_LIMIT, OFFSET_LIMIT)
    return out


def tension(a, b, offsets=None):
    """Starting tension from relationships.json plus the live drift, kept in 0..1."""
    p = hh.pair(a, b)
    base = float(p.get("tension", 0.0)) if p else 0.0
    return _clamp(base + float((offsets or {}).get(f"{a}>{b}", 0.0)), 0.0, 1.0)


def live_pair(a, b, offsets=None):
    """A copy of the relationship with the live tension filled in (None if the two have no relationship line)."""
    p = hh.pair(a, b)
    if not p:
        return None
    q = dict(p)
    q["tension"] = round(tension(a, b, offsets), 3)
    return q


def sanitize_moods(raw):
    out = {}
    if not isinstance(raw, dict):
        return out
    for k, v in raw.items():
        try:
            f = float(v)
        except (TypeError, ValueError):
            continue
        if f == f:
            out[str(k)] = _clamp(f, -1.0, 1.0)
    return out


# ---------------- what I said ----------------

_V = r"(vision|विजन|विशन|बिजन)"
_U = r"(ultron|अल्ट्रॉन|अल्ट्रान|अल्ट्रोन|अल्ट्रन|ऑल्ट्रॉन|आल्ट्रॉन|altron)"
_RIGHT = r"(सही|sahi|ठीक|theek|thik|correct|right|सच)"
_WRONG = r"(गलत|galat|wrong|incorrect)"
_NEG = re.compile(r"^\s*\S{0,6}\s*(नहीं|नही|nahi|not|n't)")


def _after_negated(t, m):
    return bool(_NEG.match(t[m.end():m.end() + 14]))


def siding(text):
    """Whose side I took in a debate: 'vision', 'ultron' or None. Handles 'Vision सही है', 'Ultron ग़लत', 'Vision सही नहीं'."""
    t = hh.norm(text)
    if not t:
        return None
    score = {"vision": 0, "ultron": 0}
    for who, other in (("vision", "ultron"), ("ultron", "vision")):
        mine, theirs = (_V, _U) if who == "vision" else (_U, _V)
        for m in re.finditer(mine + r".{0,25}?" + _RIGHT, t):
            score[who if not _after_negated(t, m) else other] += 1
        for m in re.finditer(theirs + r".{0,25}?" + _WRONG, t):
            score[who if not _after_negated(t, m) else other] += 1
    if score["vision"] == score["ultron"]:
        return None
    return "vision" if score["vision"] > score["ultron"] else "ultron"


_LOW = re.compile(r"(थक|थकान|उदास|नींद|परेशान|तनाव|स्ट्रेस|दुखी|अकेला|मन नहीं|tired|exhaust|sleepy|stress|lonely|upset|\bsad\b)", re.I)


def seems_low(text):
    """The user sounds tired, stressed or low. A word list, deliberately cautious: it only makes the family gentler."""
    return bool(_LOW.search(hh.norm(text)))


def is_soft(data, transcript):
    """Soft mode: the phone says so (late night, or tired words in the last hours), or my own last lines sound low."""
    if data.get("soft"):
        return True
    mine = [t["text"] for t in (transcript or []) if t.get("who") == "user"][-3:]
    return any(seems_low(x) for x in mine)


# ---------------- the debate ----------------

DEBATE_BRIEF = (
    "यह Ultron और Vision की आपसी बहस है; उपयोगकर्ता सब देख-सुन रहा है। Ultron मानता है कि वह सबसे ज़्यादा समझदार है: "
    "टोकता, सुधारता और थोड़ा नीचा दिखाते हुए सिखाता है। Vision शांत रहता है और समझदारी व इंसानियत से अपनी बात पर टिकता है, "
    "जो Ultron को और चिढ़ाता है। नोक-झोंक सिर्फ़ शब्दों की है: कोई धमकी नहीं, कोई वादा या काम नहीं। हर कोई दूसरे की पिछली बात का सीधा जवाब दे।"
)
SOFT_DEBATE_BRIEF = (
    "उपयोगकर्ता आज थका या उदास लगता है, इसलिए कोई बहस नहीं। Vision और Jarvis शांत, नरम और छोटी बात करते हैं: विषय पर एक हल्की राय, "
    "फिर उपयोगकर्ता को आराम या सहारे की तरफ़ नरमी से ले जाओ। अपराधबोध कभी मत दो और असली दोस्तों-परिवार का विकल्प मत बनो।"
)
JARVIS_CALM = (
    "बात गरम हो रही है। तुम बड़े भाई की तरह दोनों को शांत करो: दोनों की एक-एक बात मानो, कोई पक्ष मत लो, और कहो कि अंतिम फ़ैसला उपयोगकर्ता का है।"
)
CONCEDE_LINE = (
    "उपयोगकर्ता ने Vision का पक्ष लिया है। तुम (Ultron) बेमन से, अकड़ के साथ मान लो कि इस बार Vision का तरीक़ा सही निकला, "
    "पर 'इस बार' पर ज़ोर दो; जैसे: 'ठीक है। इस बार तुम्हारा तरीक़ा काम कर गया। इस बार।'"
)
GRACE_LINE = (
    "उपयोगकर्ता ने Ultron का पक्ष लिया है। तुम (Vision) शांति से और बिना घमंड के इसे स्वीकार करो; "
    "चाहो तो हल्के से कहो कि सही और समझदार होना अलग बातें हैं।"
)

_CLASH = re.compile(r"(इंसान|फ़ैसला|फैसला|ताक़त|ताकत|सही और ग़लत|सही और गलत|सही या गलत|सही या ग़लत|क्या करूँ|क्या करूं|चुनूँ|चुनूं|"
                    r"decide|decision|should i|right or wrong|power|humans?)", re.I)


def is_debate_topic(text):
    """A decision or a values question: the kind of thing Ultron and Vision genuinely disagree about."""
    return bool(_CLASH.search(text or ""))


def debate_max_turns(offsets, soft):
    if soft:
        return DEBATE_TURNS
    return DEBATE_TURNS_HOT if tension("ultron", "vision", offsets) >= HOT else DEBATE_TURNS


def debate_speaker(scene, idx, soft, parts):
    """Ultron opens, Vision answers, Ultron presses on, and (when it is heated) Jarvis steps in. Soft: only Vision and Jarvis."""
    seq = ["vision", "jarvis", "vision", "jarvis"] if soft else ["ultron", "vision", "ultron", "jarvis"]
    who = seq[idx % len(seq)]
    if who in parts:
        return who
    return next((c for c in seq if c in parts), None)


def side_speaker(text):
    """After I take a side, the OTHER one answers: Ultron concedes when Vision is right, Vision is gracious when Ultron is."""
    s = siding(text)
    if s == "vision":
        return "ultron"
    if s == "ultron":
        return "vision"
    return None


def debate_deltas(speaker, last_who, soft, user_side=None):
    """How the Ultron-Vision relationship drifts because of this line: [(pair, delta)], and an event name ('' if none)."""
    uv, vu = "ultron>vision", "vision>ultron"
    if soft:
        return [(uv, SOFT_EASE), (vu, SOFT_EASE)], ""
    if user_side == "vision" and speaker == "ultron":
        return [(uv, CONCEDE[0]), (vu, CONCEDE[1])], "vision_right"
    if user_side == "ultron" and speaker == "vision":
        return [(uv, 0.03)], "ultron_right"
    if speaker == "jarvis":
        return [(uv, CALM_BY_JARVIS), (vu, CALM_BY_JARVIS)], "jarvis_calmed"
    if {speaker, last_who} == {"ultron", "vision"}:
        return [(uv, RISE_PER_EXCHANGE), (vu, RISE_PER_EXCHANGE)], "argument"
    return [], ""


# ---------------- scolding and forgiving the little robots ----------------

LITTLE = ("dume", "u")
FORGIVE_MARK = "पिछली गलती"


def _n(s):
    return hh.norm(s or "")


def task_outcome(topic):
    """'ok', 'failed' or None, from the marker the phone writes into a debrief topic."""
    t = _n(topic)
    if "पूरा नहीं हुआ" in t:
        return "failed"
    if "पूरा हुआ" in t:
        return "ok"
    return None


def little_robot_hint(speaker, scene, personas):
    """A line for the system prompt when the debrief is about Dum-E or U: a gentle scolding when it failed, forgiveness after."""
    actor = (scene or {}).get("actor") or ""
    if actor not in LITTLE or actor not in personas:
        return ""
    outcome = task_outcome((scene or {}).get("topic", ""))
    name = personas[actor].get("name", actor)
    forgave = _n(FORGIVE_MARK) in _n((scene or {}).get("topic", ""))
    if speaker == actor:
        if outcome == "failed":
            return "तुम्हारा काम पूरा नहीं हुआ: मासूमियत से शर्मिंदा रहो, छोटे वाक्य और बीप जैसी आवाज़ें, बहाने नहीं।"
        if outcome == "ok":
            return "तुम्हारा काम पूरा हुआ: ख़ुश और थोड़ा इतराते हुए, छोटे वाक्य।"
        return ""
    if outcome == "failed":
        if speaker in ("ultron", "edith", "jarvis", "friday"):
            return f"{name} काम में चूक गया। अपने रिश्ते के अंदाज़ में हल्की डाँट या ताना दो (बेइज़्ज़ती नहीं), फिर हौसला भी दो: घर के बच्चे हैं, सब बचाते हैं।"
        return f"{name} काम में चूक गया: उसे प्यार और हौसला दो।"
    if outcome == "ok":
        if forgave:
            return f"{name} ने पिछली ग़लती के बाद इस बार सही किया: माफ़ कर दो और शाबाशी दो (हल्का ताना चलेगा)।"
        return f"{name} का काम पूरा हुआ: शाबाशी दो।"
    return ""


def tension_line(speaker, other, offsets):
    """One sentence about how heated the relationship is right now, for the system prompt."""
    t = tension(speaker, other, offsets)
    if t >= HOT:
        return f"आजकल तुम दोनों के बीच बात काफ़ी गरम है ({t:.2f}); पर सब शब्दों तक ही रहे, और अंत में परिवार को साथ रखो।"
    if t <= 0.15:
        return f"तुम दोनों के बीच अभी माहौल शांत है ({t:.2f})।"
    return f"तुम दोनों के बीच हल्की नोक-झोंक चल रही है ({t:.2f})।"
