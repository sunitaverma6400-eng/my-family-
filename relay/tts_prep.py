"""Makes a reply easy to SPEAK in Hindi: numbers, dates, times, percentages, money and units become spoken Hindi words;
markdown, links and emoji are dropped; the family's names are spelt the way they sound. English words stay as they are
(people really say 'battery', 'Chrome' inside Hindi sentences)."""
import re

from prompting import strip_emoji

ONES = ["शून्य", "एक", "दो", "तीन", "चार", "पाँच", "छह", "सात", "आठ", "नौ", "दस", "ग्यारह", "बारह", "तेरह", "चौदह", "पंद्रह", "सोलह",
        "सत्रह", "अठारह", "उन्नीस", "बीस", "इक्कीस", "बाईस", "तेईस", "चौबीस", "पच्चीस", "छब्बीस", "सत्ताईस", "अट्ठाईस", "उनतीस", "तीस",
        "इकतीस", "बत्तीस", "तैंतीस", "चौंतीस", "पैंतीस", "छत्तीस", "सैंतीस", "अड़तीस", "उनतालीस", "चालीस", "इकतालीस", "बयालीस",
        "तैंतालीस", "चौवालीस", "पैंतालीस", "छियालीस", "सैंतालीस", "अड़तालीस", "उनचास", "पचास", "इक्यावन", "बावन", "तिरपन", "चौवन",
        "पचपन", "छप्पन", "सत्तावन", "अट्ठावन", "उनसठ", "साठ", "इकसठ", "बासठ", "तिरसठ", "चौंसठ", "पैंसठ", "छियासठ", "सड़सठ", "अड़सठ",
        "उनहत्तर", "सत्तर", "इकहत्तर", "बहत्तर", "तिहत्तर", "चौहत्तर", "पचहत्तर", "छिहत्तर", "सतहत्तर", "अठहत्तर", "उन्यासी", "अस्सी",
        "इक्यासी", "बयासी", "तिरासी", "चौरासी", "पचासी", "छियासी", "सत्तासी", "अट्ठासी", "नवासी", "नब्बे", "इक्यानवे", "बानवे", "तिरानवे",
        "चौरानवे", "पचानवे", "छियानवे", "सत्तानवे", "अट्ठानवे", "निन्यानवे"]
assert len(ONES) == 100
MONTHS = ["जनवरी", "फ़रवरी", "मार्च", "अप्रैल", "मई", "जून", "जुलाई", "अगस्त", "सितंबर", "अक्टूबर", "नवंबर", "दिसंबर"]
DIGIT = ONES[:10]


def number_words(n):
    """Non-negative integer -> spoken Hindi (Indian grouping: सौ, हज़ार, लाख, करोड़)."""
    if n < 100:
        return ONES[n]
    parts = []
    for size, name in ((10_000_000, "करोड़"), (100_000, "लाख"), (1000, "हज़ार"), (100, "सौ")):
        q, n = divmod(n, size)
        if q:
            parts.append(number_words(q) + " " + name)
    if n:
        parts.append(ONES[n])
    return " ".join(parts)


def digits_words(s):
    return " ".join(DIGIT[int(c)] for c in s if c.isdigit())


def _int(s):
    s = s.replace(",", "")
    if len(s) > 12:
        return digits_words(s)
    return number_words(int(s))


def _hour_word(h, suffix):
    suf = (suffix or "").lower().replace(".", "")
    if suf == "am":
        part = "सुबह"
    elif suf == "pm":
        part = "दोपहर" if (h % 12) < 4 else ("शाम" if (h % 12) < 8 else "रात")
    else:
        return ""
    return part + " "


NUM = r"\d+(?:,\d{2,3})*"
_TIME = re.compile(r"\b(\d{1,2}):(\d{2})\s*([AaPp]\.?[Mm]\.?)?")
_DATE = re.compile(r"\b(\d{1,2})[/-](\d{1,2})[/-](\d{4})\b")
_PERCENT = re.compile(r"(" + NUM + r"(?:\.\d+)?)\s*%")
_MONEY = re.compile(r"(?:₹|Rs\.?\s?|INR\s?)(" + NUM + r"(?:\.\d+)?)")
_DEG = re.compile(r"(\d+(?:\.\d+)?)\s*°\s*([CF])?")
_DECIMAL = re.compile(r"\b(" + NUM + r")\.(\d+)\b")
_NUMBER = re.compile(NUM)
_LONG_DIGITS = re.compile(r"(?<![\d.,])\d{10,}(?![\d.,])")
_UNITS = [(r"\bGB\b", "जीबी"), (r"\bMB\b", "एमबी"), (r"\bKB\b", "केबी"), (r"\bkm/h\b", "किलोमीटर प्रति घंटा"), (r"\bkm\b", "किलोमीटर"),
          (r"\bkg\b", "किलोग्राम"), (r"\bmins?\b", "मिनट"), (r"\bhrs?\b", "घंटे"), (r"\bRAM\b", "रैम"), (r"\bCPU\b", "सीपीयू"),
          (r"\bAPK\b", "एपीके"), (r"\bOTP\b", "ओटीपी"), (r"\bUPI\b", "यूपीआई"), (r"\bSMS\b", "एसएमएस")]
_NAMES = [(r"J\.?A\.?R\.?V\.?I\.?S\.?", "जार्विस"), (r"F\.?R\.?I\.?D\.?A\.?Y\.?", "फ्राइडे"), (r"E\.?D\.?I\.?T\.?H\.?", "एडिथ"),
          (r"\bDum[- ]?E\b", "डम ई"), (r"\bUltron\b", "अल्ट्रॉन"), (r"\bVision\b", "विज़न"), (r"\bKaren\b", "केरन"),
          (r"\bJarvis\b", "जार्विस"), (r"\bFriday\b", "फ्राइडे"), (r"\bEdith\b", "एडिथ")]


def _dec(m):
    return _int(m.group(1)) + " दशमलव " + digits_words(m.group(2))


def _time(m):
    h, mi = int(m.group(1)), int(m.group(2))
    if h > 24 or mi > 59:
        return m.group(0)
    pre = _hour_word(h, m.group(3))
    hh = h % 12 if m.group(3) else h
    hh = 12 if (m.group(3) and hh == 0) else hh
    if mi == 0:
        return f"{pre}{number_words(hh)} बजे"
    return f"{pre}{number_words(hh)} बजकर {number_words(mi)} मिनट"


def _date(m):
    d, mo, y = int(m.group(1)), int(m.group(2)), int(m.group(3))
    if not (1 <= d <= 31 and 1 <= mo <= 12):
        return m.group(0)
    return f"{number_words(d)} {MONTHS[mo - 1]} {number_words(y)}"


def _num_or_dec(txt):
    return _dec(re.match(r"(" + NUM + r")\.(\d+)", txt)) if "." in txt else _int(txt)


def prepare(text):
    t = strip_emoji(str(text or ""))
    t = re.sub(r"```.*?```", " ", t, flags=re.S)
    t = re.sub(r"https?://\S+", " लिंक ", t)
    t = re.sub(r"[*_#`>|~]+", " ", t)
    t = re.sub(r"^\s*[-•]\s+", "", t, flags=re.M)
    for pat, rep in _NAMES:
        t = re.sub(pat, rep, t)
    t = _DATE.sub(_date, t)
    t = _TIME.sub(_time, t)
    t = _MONEY.sub(lambda m: _num_or_dec(m.group(1)) + " रुपये", t)
    t = _PERCENT.sub(lambda m: _num_or_dec(m.group(1)) + " प्रतिशत", t)
    t = _DEG.sub(lambda m: _num_or_dec(m.group(1)) + " डिग्री" + {"C": " सेल्सियस", "F": " फ़ारेनहाइट"}.get(m.group(2) or "", ""), t)
    t = _LONG_DIGITS.sub(lambda m: digits_words(m.group(0)), t)
    t = _DECIMAL.sub(_dec, t)
    t = _NUMBER.sub(lambda m: _int(m.group(0)), t)
    for pat, rep in _UNITS:
        t = re.sub(pat, rep, t)
    t = t.replace("&", " और ").replace("+", " प्लस ").replace("=", " बराबर ")
    t = re.sub(r"\s+", " ", t).strip()
    return t
