"""M12: the household. Calling a character by name, Jarvis routing unnamed talk, family reactions, moods.

Everything here is words only. What a character may DO is decided by tools.json and by the app's own code, never by
the relationships or moods in this file.
"""
import hashlib
import json
import os
import re

import research as research_mod
from family import _brief, _obj, classify, rank_peers
from prompting import language_ok, mood_line, strip_emoji  # noqa: F401  (mood_line lives in prompting; re-exported here)
from router import AllBusy

BASE = os.path.dirname(os.path.abspath(__file__))


def load_relationships(path=None):
    path = path or os.path.join(BASE, "config", "relationships.json")
    with open(path, encoding="utf-8") as f:
        return json.load(f)


REL = load_relationships()

# Spellings people and speech recognisers actually produce (kept in step with the phone's WakeNames).
ALIASES = {
    "jarvis": ["jarvis", "जार्विस", "जारविस", "जार्वीस", "जर्विस", "जार्विश", "जरविस", "जारविश", "जार्विज"],
    "friday": ["friday", "फ्राइडे", "फ्रायडे", "फ्राईडे", "फ्राइड", "फ्रेडे", "फ्राइडै"],
    "edith": ["edith", "एडिथ", "ईडिथ", "एडीथ", "एडिट", "अडिथ", "एडिस", "ईडिस"],
    "vision": ["vision", "विजन", "विशन", "बिजन", "विज़न"],
    "ultron": ["ultron", "अल्ट्रॉन", "अल्ट्रान", "अल्ट्रोन", "ऑल्ट्रॉन", "अल्ट्रन", "आल्ट्रॉन", "ultran", "altron"],
    "dume": ["dum e", "dume", "dummy", "डम ई", "डमी", "डुम ई", "दम ई", "डम्मी"],
    "karen": ["karen", "कैरेन", "केरन", "करेन", "कैरन"],
}
GREET = {"हे", "ओ", "अरे", "ऐ", "ओए", "सुनो", "सुन", "ok", "okay", "hey", "hi", "hello", "oye", "हेलो", "हैलो", "ओके"}
FILLER = {"जी", "please", "plz", "प्लीज", "ज़रा", "जरा", "zara", "तुम", "आप"}
GREETINGS = {"hi", "hello", "hey", "hii", "नमस्ते", "नमस्कार", "हेलो", "हैलो", "हाय", "सुप्रभात", "good morning", "good night",
             "good evening", "शुभ रात्रि", "शुभरात्रि", "गुड मॉर्निंग", "गुड नाइट", "गुड मॉर्निंग", "सलाम"}


def norm(s):
    s = (s or "").lower().replace("\u093c", "").replace("\u200d", "").replace("\u200c", "")
    s = re.sub(r"[,.!?।:;\-–—'\"“”()]", " ", s)
    return re.sub(r"\s+", " ", s).strip()


def detect_named(message, ids=None):
    """(character_id, rest_of_sentence) when the user called someone by name at the start or the very end, else None.

    A name in the middle of a sentence ('Vision ka matlab kya hai?' aside, 'Edith ne kya kaha') is not a call.
    'vision' also being an ordinary word is why only the start (after a greeting) and the end count.
    """
    ids = set(ids or ALIASES)
    toks = norm(message).split(" ")
    toks = [t for t in toks if t]
    if not toks:
        return None
    for i in range(len(toks)):
        if i > 0 and not all(t in GREET for t in toks[:i]):
            break
        for cid, names in ALIASES.items():
            if cid not in ids:
                continue
            for a in names:
                parts = a.split(" ")
                if toks[i:i + len(parts)] == parts:
                    rest = [t for t in toks[i + len(parts):]]
                    while rest and rest[0] in FILLER:
                        rest.pop(0)
                    return cid, " ".join(rest)
        if i >= 3:
            break
    # a call at the very end: "... chrome kholo friday"
    for cid, names in ALIASES.items():
        if cid not in ids:
            continue
        for a in names:
            parts = a.split(" ")
            if len(toks) > len(parts) and toks[-len(parts):] == parts:
                return cid, " ".join(toks[:-len(parts)])
    # U is one letter: only "U, ..." / "यू, ..." written as a call counts
    if "u" in ids:
        m = re.match(r"^\s*(?:(?:hey|ok|okay|हे|ओ)\s+)?(u|यू)\s*[,:।!]\s*(.+)$", (message or ""), re.I | re.S)
        if m:
            return "u", norm(m.group(2))
    return None


def _jarvis_name(personas):
    return personas.get("jarvis", {}).get("name", "Jarvis")


def route(message, personas, adj=None, talent=None):
    """Who answers. Named -> that character. Otherwise Jarvis decides: himself, unless someone is clearly better.

    The decision is made from the talent registry (no extra model call, so it costs no quota and is predictable).
    """
    named = detect_named(message, personas)
    if named:
        cid, rest = named
        return {"character": cid, "how": "named", "command": rest, "domain": None, "announce": "", "score": None}
    low = norm(message)
    if low in GREETINGS and "friday" in personas:
        return {"character": "friday", "how": "jarvis_routed", "command": message, "domain": "daily_life", "score": None,
                "announce": f"{_jarvis_name(personas)}: यह सुबह-शाम की बात है, {personas['friday']['name']} जवाब देगी।"}
    doms = classify(message, talent)
    ranked = rank_peers(message, "", adj=adj, personas=personas, talent=talent)
    jar = next((r for r in ranked if r[0] == "jarvis"), ("jarvis", 0.0, "general"))
    best = ranked[0] if ranked else jar
    if doms[0][0] == "general" or best[0] == "jarvis" or best[1] < 0.6 or best[1] <= jar[1] + 0.05:
        return {"character": "jarvis", "how": "jarvis", "command": message, "domain": doms[0][0], "announce": "", "score": jar[1]}
    return {"character": best[0], "how": "jarvis_routed", "command": message, "domain": best[2], "score": best[1],
            "announce": f"{_jarvis_name(personas)}: यह {personas[best[0]]['name']} का काम है, उसे बुलाता हूँ।"}


# ---------------- reactions ----------------

def pair(a, b):
    for p in REL["pairs"]:
        if p["from"] == a and p["to"] == b:
            return p
    return None


def _seed(*parts):
    return int(hashlib.sha256("|".join(str(p) for p in parts).encode()).hexdigest()[:8], 16)


def pick_reactor(speaker, personas, seed):
    cands = []
    for p in REL["pairs"]:
        if p["to"] == speaker and p["from"] in personas and p["from"] != speaker:
            w = 0.3 + p.get("tension", 0.0) + 0.2 * p.get("warmth", 0.0) + (0.3 if p.get("playful") else 0.0)
            cands.append((w, p))
    if not cands:
        return None
    cands.sort(key=lambda x: (-x[0], x[1]["from"]))
    top = cands[:3]
    return top[seed % len(top)][1]


def react(router, personas, data):
    """At most ONE short comment from another family member on what was just said. Quiet is the normal result.

    Never for urgent moments or private topics (health, money, feelings, relationships); never a promise or a tool call.
    The phone adds its own rate limit (a few per day, minutes apart) and shows the comment openly in the chat.
    """
    speaker = str(data.get("speaker") or "").lower()
    user_text = str(data.get("user_text") or "")[:600]
    reply = str(data.get("reply_text") or "")[:600]
    quiet = lambda why, **kw: {"degraded": False, "reaction": None, "why": why, **kw}  # noqa: E731
    if speaker not in personas:
        return quiet("unknown_speaker")
    if data.get("urgent"):
        return quiet("urgent")
    if len(reply.strip()) < 8:
        return quiet("too_short")
    if research_mod.is_sensitive_topic(user_text + " " + reply):
        return quiet("private_topic")
    chance = int(data.get("chance_percent") if data.get("chance_percent") is not None else REL["reactions"]["chance_percent"])
    seed = _seed(speaker, user_text, reply)
    if not data.get("force") and (seed % 100) >= max(0, min(100, chance)):
        return quiet("not_this_time")
    link = pick_reactor(speaker, personas, seed >> 7)
    if link is None:
        return quiet("no_one_to_react")
    me, other = personas[link["from"]], personas[speaker]
    sys_prompt = _brief(me) + "\n# अभी की स्थिति\n" + (
        f"{other['name']} ने उपयोगकर्ता को अभी जवाब दिया है। तुम्हारा उससे रिश्ता: {link['relation']}। "
        f"तुम उसे '{link['address']}' कहकर बुलाते हो। नोक-झोंक का स्तर (0-1): {link.get('tension', 0)}। "
        + (link.get("note", "") or "")
        + (" (भीतर से तुम्हें उस पर गर्व है, पर लगभग कभी कहते नहीं।)" if link.get("secret_pride") else "")
        + (f" बहस के विषय: {', '.join(link['clash_topics'])}।" if link.get("clash_topics") else ""))
    ask = (f"उपयोगकर्ता ने कहा: {user_text}\n{other['name']} ने जवाब दिया: {reply}\n\n"
           "अगर कुछ जोड़ने लायक़ है तो अपने किरदार में सिर्फ़ एक छोटा वाक्य (अधिकतम 20 शब्द) कहो, नहीं तो चुप रहो। "
           "यह सिर्फ़ बातों की नोक-झोंक या हल्की टिप्पणी है: कोई वादा, कोई काम, कोई औज़ार, कोई नई जानकारी मत गढ़ो। "
           'सिर्फ़ JSON दो: {"say": "<वाक्य, या चुप रहना हो तो ख़ाली>"}')
    try:
        res = router.complete("fast", [{"role": "system", "content": sys_prompt}, {"role": "user", "content": ask}],
                              temperature=0.8, max_tokens=140, priority=4)
    except AllBusy as e:
        return {"degraded": True, "reaction": None, "why": "busy", "retry_after_s": e.retry_after_s}
    text = strip_emoji(str(_obj(res.text).get("say") or "")).strip()
    text = re.sub(r"\s+", " ", text)[:int(REL["reactions"]["max_chars"])]
    if not text or not language_ok(text):
        return quiet("stayed_quiet", provider=res.provider)
    return {"degraded": False, "reaction": {"who": link["from"], "to": speaker, "text": text, "relation": link["relation"]},
            "why": "ok", "provider": res.provider, "model": res.model}


# ---------------- moods ----------------

def split_mood(context):
    """The phone sends the character's mood inside `context` (a number -1..1). Returns (context_without_it, mood or None)."""
    if not isinstance(context, dict) or "mood" not in context:
        return context, None
    ctx = {k: v for k, v in context.items() if k != "mood"}
    try:
        m = float(context["mood"])
    except (TypeError, ValueError):
        return ctx, None
    return ctx, max(-1.0, min(1.0, m))
