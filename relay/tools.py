"""Phone-tool layer on the relay side: registry, per-character permissions, output parsing, validation.

The model only *proposes* tool calls. Anything not on the character's allow-list, or with invalid
arguments, is dropped here; the Android app checks risk again in its own code before running anything.
"""
import datetime
import json
import os
import re

from memorykit import is_sensitive

BASE = os.path.dirname(os.path.abspath(__file__))
MAX_CALLS = 3


def load_tools(path=None):
    path = path or os.path.join(BASE, "config", "tools.json")
    with open(path, encoding="utf-8") as f:
        return json.load(f)


REG = load_tools()


def _int(v, lo, hi):
    if isinstance(v, bool):
        raise ValueError("not an int")
    if isinstance(v, str) and re.fullmatch(r"\s*-?\d+\s*", v):
        v = int(v)
    if isinstance(v, float) and v.is_integer():
        v = int(v)
    if not isinstance(v, int) or not (lo <= v <= hi):
        raise ValueError("int out of range")
    return v


def _str(v, maxlen, required=True):
    if v is None or v == "":
        if required:
            raise ValueError("missing text")
        return ""
    if not isinstance(v, str):
        raise ValueError("not text")
    v = re.sub(r"\s+", " ", v).strip()
    if required and not v:
        raise ValueError("missing text")
    return v[:maxlen]


def _bool(v):
    if isinstance(v, bool):
        return v
    if isinstance(v, str) and v.strip().lower() in ("true", "on", "yes", "1"):
        return True
    if isinstance(v, str) and v.strip().lower() in ("false", "off", "no", "0"):
        return False
    raise ValueError("not a bool")


def _choice(v, options):
    if not isinstance(v, str) or v.strip().lower() not in options:
        raise ValueError("bad choice")
    return v.strip().lower()


def _fact_long(v):
    s = _str(v, 400)
    if is_sensitive(s):
        raise ValueError("sensitive")
    return s


def _fact(v):
    s = _str(v, 200)
    if is_sensitive(s):
        raise ValueError("sensitive")
    return s


PERSONA_IDS = ("jarvis", "friday", "edith", "vision", "ultron", "dume", "u", "karen")


def _date(v):
    s = _str(v, 10)
    try:
        datetime.date.fromisoformat(s)
    except ValueError:
        raise ValueError("bad date")
    return s


VALIDATORS = {
    "add_calendar_event": lambda a: {"title": _str(a.get("title"), 80), "date": _date(a.get("date")),
                                     "hour": _int(a.get("hour"), 0, 23), "minute": _int(a.get("minute", 0), 0, 59),
                                     "duration_min": _int(a.get("duration_min", 60), 5, 1440)},
    "set_brightness": lambda a: {"percent": _int(a.get("percent"), 0, 100)},
    "bluetooth_panel": lambda a: {},
    "device_info": lambda a: {"what": _choice(a.get("what", "all"), ("battery", "storage", "network", "all"))},
    "copy_text": lambda a: {"text": _str(a.get("text"), 500)},
    "media_control": lambda a: {"action": _choice(a.get("action"), ("play", "pause", "next", "previous"))},
    "recall": lambda a: {"query": _str(a.get("query"), 100)},
    "usage_stats": lambda a: {"days": _int(a.get("days", 1), 1, 7)},
    "read_notifications": lambda a: {"limit": _int(a.get("limit", 10), 1, 20)},
    "dismiss_notifications": lambda a: {"app": _str(a.get("app"), 40)},
    "send_sms": lambda a: {"contact": _str(a.get("contact"), 60), "text": _str(a.get("text"), 300)},
    "send_whatsapp": lambda a: {"contact": _str(a.get("contact"), 60), "text": _str(a.get("text"), 300)},
    "share_text": lambda a: {"text": _str(a.get("text"), 500)},
    "clear_cache": lambda a: {},
    "edit_rule": lambda a: {"name": _str(a.get("name"), 60), "action": _choice(a.get("action"), ("enable", "disable", "delete"))},
    "camera_look": lambda a: {"mode": _choice(a.get("mode", "ask"), ("ocr", "identify", "ask")), "question": str(a.get("question") or "").strip()[:200]},
    "reply_notification": lambda a: {"app": _str(a.get("app"), 40), "text": _str(a.get("text"), 300)},
    "find_file": lambda a: {"name": _str(a.get("name"), 80)},
    "organise_downloads": lambda a: {},
    "undo_organise": lambda a: {},
    "delete_file": lambda a: {"name": _str(a.get("name"), 120)},
    "restore_file": lambda a: {"name": _str(a.get("name"), 120)},
    "search_in_app": lambda a: {"app": _str(a.get("app"), 40), "query": _str(a.get("query"), 100)},
    "delegate": lambda a: {"to": _choice(a.get("to"), PERSONA_IDS), "task": _str(a.get("task"), 300)},
    "set_dnd": lambda a: {"on": _bool(a.get("on"))},
    "set_volume": lambda a: {"stream": _choice(a.get("stream", "media"), ("media", "ring", "alarm", "notification")),
                             "percent": _int(a.get("percent"), 0, 100)},
    "wifi_panel": lambda a: {},
    "battery_saver": lambda a: {},
    "propose_rule": lambda a: {"teaching": _str(a.get("teaching"), 300)},
    "screen_task": lambda a: {"goal": _str(a.get("goal"), 300)},
    "research": lambda a: {"query": _str(a.get("query"), 200)},
    "ask_family": lambda a: {"question": _str(a.get("question"), 300)},
    "remember_fact": lambda a: {"fact": _fact(a.get("fact")), "importance": _int(a.get("importance", 3), 1, 5)},
    "set_alarm": lambda a: {"hour": _int(a.get("hour"), 0, 23), "minute": _int(a.get("minute", 0), 0, 59),
                            "label": _str(a.get("label"), 40, required=False)},
    "set_timer": lambda a: {"seconds": _int(a.get("seconds"), 1, 86400), "label": _str(a.get("label"), 40, required=False)},
    "set_reminder": lambda a: {"hour": _int(a.get("hour"), 0, 23), "minute": _int(a.get("minute", 0), 0, 59),
                               "text": _str(a.get("text"), 80)},
    "add_note": lambda a: {"text": _fact_long(a.get("text")), "kind": _choice(a.get("kind", "note"), ("note", "journal"))},
    "open_app": lambda a: {"app": _str(a.get("app"), 40)},
    "torch": lambda a: {"on": _bool(a.get("on"))},
    "call_contact": lambda a: {"contact": _str(a.get("contact"), 60)},
}


# ---- M24: location / weather / maps / calendar read / contacts / clipboard / battery / calculator / routines ----
ROUTINE_PRESETS = ("good_night", "good_morning", "focus", "meeting", "movie", "reset")
# only light, low-risk tools may be chained; open_app moves the screen, so it may only be the last step
ROUTINE_STEP_TOOLS = ("set_alarm", "set_timer", "set_reminder", "set_dnd", "set_volume", "set_brightness",
                      "torch", "media_control", "open_app")


def _routine_steps(steps):
    if not isinstance(steps, list) or not 1 <= len(steps) <= 6:
        raise ValueError("bad steps")
    clean = []
    for s in steps:
        if not isinstance(s, dict) or s.get("tool") not in ROUTINE_STEP_TOOLS:
            raise ValueError("step not allowed")
        args = s.get("args")
        clean.append({"tool": s["tool"], "args": VALIDATORS[s["tool"]](args if isinstance(args, dict) else {})})
    if any(c["tool"] == "open_app" for c in clean[:-1]):
        raise ValueError("open_app must be last")
    return clean


def _routine_name(v):
    s = _str(v, 30)
    if not re.fullmatch(r"[\w\u0900-\u097F -]{1,30}", s):
        raise ValueError("bad routine name")
    return s


def _routine(a):
    name = _routine_name(a.get("name"))
    key = name.lower()
    if key in ROUTINE_PRESETS:
        return {"name": key}
    if key == "custom":
        return {"name": "custom", "steps": _routine_steps(a.get("steps"))}
    return {"name": name}  # a routine the user saved on the phone; the phone says if it does not exist


def _routine_save(a):
    name = _routine_name(a.get("name"))
    if name.lower() in ROUTINE_PRESETS + ("custom",):
        raise ValueError("reserved name")
    return {"name": name, "steps": _routine_steps(a.get("steps"))}


VALIDATORS.update({
    "get_location": lambda a: {},
    "weather": lambda a: {"city": _str(a.get("city"), 60, required=False), "days": _int(a.get("days", 1), 1, 3)},
    "navigate": lambda a: {"place": _str(a.get("place"), 100),
                           "mode": _choice(a.get("mode", "drive"), ("drive", "walk", "transit", "bike"))},
    "read_calendar": lambda a: {"range": _choice(a.get("range", "today"), ("today", "tomorrow", "week"))},
    "find_contact": lambda a: {"name": _str(a.get("name"), 60)},
    "read_clipboard": lambda a: {},
    "battery_status": lambda a: {},
    "calculate": lambda a: {"expr": _str(a.get("expr"), 120)},
    "routine": _routine,
})


# ---- M25: space, Earth, biology, alien tools ----
PLANETS = ("mercury", "venus", "earth", "moon", "mars", "jupiter", "saturn", "uranus", "neptune", "pluto", "sun")
LIGHT_TARGETS = ("moon", "sun", "mars", "jupiter", "saturn", "neptune", "pluto", "voyager1", "proxima", "sirius",
                 "galaxy_center", "andromeda")
BODY_TOPICS = ("heart", "brain", "lungs", "liver", "kidneys", "skin", "bones", "blood", "eyes", "stomach", "muscles",
               "teeth", "dna", "cells")
HZ_STARS = ("sun", "proxima", "trappist1", "alpha_cen_a", "sirius", "tau_ceti", "epsilon_eridani", "barnards_star")
NATURE_KINDS = ("all", "birds", "plants", "insects", "mammals", "reptiles", "fungi")


def _dna(v):
    if not isinstance(v, str):
        raise ValueError("not text")
    s = re.sub(r"\s+", "", v).upper()
    if not re.fullmatch(r"[ACGTU]{3,300}", s) or ("T" in s and "U" in s):
        raise ValueError("bad sequence")
    return s


VALIDATORS.update({
    "space_today": lambda a: {},
    "iss_now": lambda a: {},
    "sky_tonight": lambda a: {"city": _str(a.get("city"), 60, required=False)},
    "moon_phase": lambda a: {},
    "planet_info": lambda a: {"planet": _choice(a.get("planet", "earth"), PLANETS)},
    "weight_on_planet": lambda a: {"kg": _int(a.get("kg", 60), 1, 500),
                                   "planet": _choice(a.get("planet", "all"), PLANETS + ("all",))},
    "light_travel": lambda a: {"to": _choice(a.get("to"), LIGHT_TARGETS)},
    "rocket_launches": lambda a: {},
    "asteroid_watch": lambda a: {},
    "earthquakes_now": lambda a: {"min_mag": _int(a.get("min_mag", 4), 2, 8)},
    "air_quality": lambda a: {"city": _str(a.get("city"), 60, required=False)},
    "solar_storm": lambda a: {},
    "sun_times": lambda a: {"city": _str(a.get("city"), 60, required=False)},
    "species_info": lambda a: {"name": _str(a.get("name"), 60), "lang": _choice(a.get("lang", "hi"), ("hi", "en"))},
    "nature_nearby": lambda a: {"city": _str(a.get("city"), 60, required=False),
                                "kind": _choice(a.get("kind", "all"), NATURE_KINDS)},
    "dna_translate": lambda a: {"seq": _dna(a.get("seq"))},
    "body_facts": lambda a: {"topic": _choice(a.get("topic"), BODY_TOPICS)},
    "drake_equation": lambda a: {"preset": _choice(a.get("preset", "moderate"), ("pessimistic", "moderate", "optimistic")),
                                 "L": _int(a.get("L", 0), 0, 10000000)},
    "habitable_zone": lambda a: {"star": _choice(a.get("star", "sun"), HZ_STARS)},
    "exoplanet_finder": lambda a: {"kind": _choice(a.get("kind", "earthlike"), ("earthlike", "nearest", "biggest", "recent"))},
    "fermi_paradox": lambda a: {},
})


# ---- M26: briefing, translate, currency, music, mail, calls, SMS spending, vision, vault, schedule, home ----
LANGS = ("hi", "en", "ur", "bn", "ta", "te", "mr", "gu", "pa", "ml", "kn", "fr", "de", "es", "ja", "zh-cn", "ar", "ru")
SCHEDULABLE = ("daily_briefing", "routine", "weather", "read_calendar", "sun_times", "air_quality", "battery_status",
               "moon_phase", "space_today", "sky_tonight", "notification_digest", "set_dnd", "set_volume", "set_brightness")


def _num(v, lo, hi):
    if isinstance(v, bool):
        raise ValueError("not a number")
    if isinstance(v, str):
        v = float(v.strip().replace(",", ""))
    if not isinstance(v, (int, float)) or v != v or not (lo <= v <= hi):
        raise ValueError("number out of range")
    return float(v)


def _text(v, maxlen, required=True):
    """Like _str but keeps line breaks (mail bodies)."""
    if v is None or v == "":
        if required:
            raise ValueError("missing text")
        return ""
    if not isinstance(v, str):
        raise ValueError("not text")
    v = v.strip()
    if required and not v:
        raise ValueError("missing text")
    return v[:maxlen]


def _code(v):
    if not isinstance(v, str) or not re.fullmatch(r"[A-Za-z]{3}", v.strip()):
        raise ValueError("bad currency code")
    return v.strip().upper()


def _email_or_blank(v):
    if v is None or v == "":
        return ""
    if not isinstance(v, str) or not re.fullmatch(r"[^@\s,;]{1,64}@[^@\s,;]{1,120}\.[^@\s,;]{2,}", v.strip()):
        raise ValueError("bad email")
    return v.strip()


def _hhmm(v):
    m = re.fullmatch(r"\s*([01]?\d|2[0-3]):([0-5]\d)\s*", v) if isinstance(v, str) else None
    if not m:
        raise ValueError("bad time")
    return "%02d:%s" % (int(m.group(1)), m.group(2))


def _schedule(a):
    tool = _choice(a.get("tool"), SCHEDULABLE)
    args = a.get("args")
    return {"tool": tool, "at": _hhmm(a.get("at")),
            "repeat": _choice(a.get("repeat", "daily"), ("daily", "weekdays", "weekend")),
            "args": VALIDATORS[tool](args if isinstance(args, dict) else {})}


def _ha_url(v):
    if not isinstance(v, str):
        raise ValueError("bad url")
    s = v.strip().rstrip("/")
    if not (re.fullmatch(r"https://[^\s/]{3,150}(:\d{1,5})?(/[^\s]{0,100})?", s)
            or re.fullmatch(r"http://homeassistant\.local(:\d{1,5})?", s)):
        raise ValueError("only https:// or http://homeassistant.local")
    return s


def _ha_token(v):
    if not isinstance(v, str) or not re.fullmatch(r"[A-Za-z0-9._~+/=-]{20,600}", v.strip()):
        raise ValueError("bad token")
    return v.strip()


VALIDATORS.update({
    "daily_briefing": lambda a: {"city": _str(a.get("city"), 60, required=False)},
    "notification_digest": lambda a: {},
    "translate": lambda a: {"text": _text(a.get("text"), 400), "to": _choice(a.get("to"), LANGS),
                            "from": _choice(a.get("from", "auto"), ("auto",) + LANGS)},
    "convert_currency": lambda a: {"amount": _num(a.get("amount", 1), 0.0001, 1e12), "from": _code(a.get("from")),
                                   "to": _code(a.get("to"))},
    "play_music": lambda a: {"query": _str(a.get("query"), 100),
                             "app": _choice(a.get("app", "auto"), ("auto", "spotify", "youtube_music", "youtube"))},
    "compose_email": lambda a: {"to": _email_or_blank(a.get("to")), "subject": _str(a.get("subject"), 150, required=False),
                                "body": _text(a.get("body"), 1500, required=False)},
    "missed_calls": lambda a: {"days": _int(a.get("days", 7), 1, 30)},
    "expense_summary": lambda a: {"days": _int(a.get("days", 30), 1, 90)},
    "screenshot_explain": lambda a: {"question": _str(a.get("question"), 200, required=False)},
    "scan_document": lambda a: {"save_pdf": _bool(a.get("save_pdf", True))},
    "vault_save": lambda a: {"label": _str(a.get("label"), 40), "secret": _text(a.get("secret"), 500)},
    "vault_get": lambda a: {"label": _str(a.get("label"), 40)},
    "vault_list": lambda a: {},
    "vault_delete": lambda a: {"label": _str(a.get("label"), 40)},
    "schedule_tool": _schedule,
    "routine_save": _routine_save,
    "routine_list": lambda a: {},
    "routine_delete": lambda a: {"name": _routine_name(a.get("name"))},
    "home_setup": lambda a: {"url": _ha_url(a.get("url")), "token": _ha_token(a.get("token"))},
    "home_status": lambda a: {"filter": _str(a.get("filter"), 60, required=False),
                              "domain": _choice(a.get("domain", "all"), ("all", "light", "switch", "fan", "climate", "sensor"))},
    "home_control": lambda a: {"entity": _str(a.get("entity"), 80), "action": _choice(a.get("action"), ("on", "off", "toggle"))},
})


# ---- M27: mail, MQTT, plugins, sync, offline AI, live interpreter ----
def _host(v):
    if not isinstance(v, str) or not re.fullmatch(r"[A-Za-z0-9]([A-Za-z0-9.-]{1,98}[A-Za-z0-9])?", v.strip()):
        raise ValueError("bad host")
    return v.strip()


def _ascii_secret(v, lo, hi, drop_spaces=True):
    """App passwords are shown in groups ("abcd efgh ..."), so spaces are dropped for those; a token must not contain any."""
    if not isinstance(v, str):
        raise ValueError("bad secret")
    s = v.replace(" ", "") if drop_spaces else v.strip()
    if not (lo <= len(s) <= hi) or not all(33 <= ord(c) <= 126 for c in s):
        raise ValueError("bad secret")
    return s


def _port(v, default):
    return _int(default if v is None else v, 1, 65535)


def _topic(v, wildcards):
    if not isinstance(v, str):
        raise ValueError("bad topic")
    s = v.strip()
    pat = r"[A-Za-z0-9/_.$+#-]{1,150}" if wildcards else r"[A-Za-z0-9/_.$-]{1,150}"
    if not re.fullmatch(pat, s) or s.startswith("$SYS") and not wildcards:
        raise ValueError("bad topic")
    if wildcards and ("#" in s and not (s == "#" or s.endswith("/#"))):
        raise ValueError("bad topic")
    return s


def _https_url(v):
    if not isinstance(v, str):
        raise ValueError("bad url")
    s = v.strip()
    if not re.fullmatch(r"https://[A-Za-z0-9]([A-Za-z0-9.-]{1,98}[A-Za-z0-9])?(:\d{1,5})?(/[^\s]{0,250})?", s):
        raise ValueError("only https:// addresses")
    return s


def _auth_header(v):
    if v is None or v == "":
        return ""
    if not isinstance(v, str) or not re.fullmatch(r"[\x21-\x7e ]{1,200}", v.strip()):
        raise ValueError("bad auth header")
    return v.strip()


def _plugin_name(v):
    s = _str(v, 30)
    if not re.fullmatch(r"[\w\u0900-\u097F -]{1,30}", s):
        raise ValueError("bad plugin name")
    return s


def _gist_id(v):
    if v is None or v == "":
        return ""
    if not isinstance(v, str) or not re.fullmatch(r"[0-9a-f]{20,40}", v.strip()):
        raise ValueError("bad gist id")
    return v.strip()


VALIDATORS.update({
    "mail_setup": lambda a: {"host": _host(a.get("host", "imap.gmail.com")), "port": _port(a.get("port"), 993),
                             "user": _str(a.get("user"), 100), "password": _ascii_secret(a.get("password"), 8, 64)},
    "mail_inbox": lambda a: {"mode": _choice(a.get("mode", "unread"), ("unread", "latest")), "count": _int(a.get("count", 5), 1, 10)},
    "mail_read": lambda a: {"mode": _choice(a.get("mode", "unread"), ("unread", "latest")), "which": _int(a.get("which", 1), 1, 10)},
    "mqtt_setup": lambda a: {"host": _host(a.get("host")), "port": _port(a.get("port"), 1883),
                             "user": _str(a.get("user"), 64, required=False),
                             "password": _text(a.get("password"), 64, required=False), "tls": _bool(a.get("tls", False))},
    "mqtt_publish": lambda a: {"topic": _topic(a.get("topic"), False), "message": _text(a.get("message"), 500),
                               "retain": _bool(a.get("retain", False))},
    "mqtt_read": lambda a: {"topic": _topic(a.get("topic"), True), "wait": _int(a.get("wait", 5), 1, 15)},
    "translate_live": lambda a: {"a": _choice(a.get("a", "hi"), LANGS), "b": _choice(a.get("b", "en"), LANGS)},
    "plugin_save": lambda a: {"name": _plugin_name(a.get("name")), "url": _https_url(a.get("url")),
                              "method": _choice(a.get("method", "get"), ("get", "post")),
                              "body": _text(a.get("body"), 500, required=False), "auth": _auth_header(a.get("auth"))},
    "plugin_list": lambda a: {},
    "plugin_run": lambda a: {"name": _plugin_name(a.get("name")), "input": _text(a.get("input"), 300, required=False)},
    "plugin_delete": lambda a: {"name": _plugin_name(a.get("name"))},
    "sync_setup": lambda a: {"token": _ascii_secret(a.get("token"), 20, 255, drop_spaces=False), "passphrase": _text(a.get("passphrase"), 100),
                             "gist_id": _gist_id(a.get("gist_id"))},
    "sync_push": lambda a: {},
    "sync_pull": lambda a: {},
    "offline_ai": lambda a: {"question": _str(a.get("question"), 400)},
})


def allowed_for(character, requested, reg=None):
    """Tools this character may use AND the app says it can run."""
    reg = reg or REG
    perm = reg["permissions"].get(character, [])
    if not isinstance(requested, list):
        return []
    req = {str(x) for x in requested}
    typed_by_hand = set(reg.get("screen_only", []))  # secrets and logins: only ever typed on the phone's own screen, never via the AI
    return [t for t in perm if t in req and t in reg["tools"] and t in VALIDATORS and t not in typed_by_hand]


def describe(names, reg=None):
    reg = reg or REG
    return [{"name": n, "desc": reg["tools"][n]["desc"], "args": reg["tools"][n]["args"], "risk": reg["tools"][n]["risk"]}
            for n in names]


def parse_output(text):
    """Model output -> (speech, raw_calls). Falls back to plain text when it is not our JSON shape."""
    t = (text or "").strip()
    t = re.sub(r"^```(?:json)?\s*", "", t, flags=re.I)
    t = re.sub(r"\s*```$", "", t)
    s, e = t.find("{"), t.rfind("}")
    if s != -1 and e > s:
        try:
            obj = json.loads(t[s:e + 1])
        except ValueError:
            obj = None
        if isinstance(obj, dict) and ("speech" in obj or "tool_calls" in obj):
            calls = obj.get("tool_calls")
            sp = obj.get("speech")
            return (sp.strip() if isinstance(sp, str) else ""), (calls if isinstance(calls, list) else [])
    return (text or "").strip(), []


def validate_calls(raw, allowed, reg=None):
    reg = reg or REG
    clean, notes = [], []
    for item in raw[:MAX_CALLS] if isinstance(raw, list) else []:
        name = item.get("name") if isinstance(item, dict) else None
        if name not in allowed:
            notes.append(f"dropped:{name}:not_allowed")
            continue
        args = item.get("args")
        try:
            ok = VALIDATORS[name](args if isinstance(args, dict) else {})
        except ValueError as ex:
            notes.append(f"dropped:{name}:{ex}")
            continue
        risk = reg["tools"][name]["risk"]
        clean.append({"id": f"c{len(clean) + 1}", "name": name, "args": ok, "risk": risk, "confirm": risk != "low"})
    return clean, notes
