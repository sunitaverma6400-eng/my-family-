"""M26: Python mirror of the pure logic in Expense.kt (bank SMS parser) and M26Tools.kt (translate chunking, script detection).

Kotlin cannot be compiled where this was written, so the patterns are read straight out of the Kotlin source and
run on sample messages here.  Run:  python3 tools/offline_check/m26_check.py
"""
import os
import re
import sys
import unicodedata

HERE = os.path.dirname(os.path.abspath(__file__))
D = os.path.join(HERE, "..", "..", "android", "app", "src", "main", "java", "com", "stark", "family")
exp = open(os.path.join(D, "Expense.kt"), encoding="utf-8").read()
m26 = open(os.path.join(D, "M26Tools.kt"), encoding="utf-8").read()


def kt_regex(name, consts=None):
    """Takes `private val NAME = Regex("...", RegexOption.IGNORE_CASE)` out of Expense.kt and turns it into a Python regex."""
    m = re.search(r"val %s = Regex\((.*?)(?:, RegexOption\.IGNORE_CASE)?\)\n" % name, exp, re.S)
    assert m, name
    src = m.group(1)
    # join "a" + "b" pieces and resolve the $NAME / $END templates
    parts = re.findall(r'"((?:\\.|[^"\\])*)"', src)
    text = "".join(parts)
    text = bytes(text, "utf-8").decode("unicode_escape").encode("latin-1").decode("utf-8") if "\\\\" not in text else text
    return text


def kt_string(name):
    m = re.search(r'const val %s = "((?:\\.|[^"\\])*)"' % name, exp)
    return m.group(1)


def pyre(kotlin_literal_pieces):
    # Kotlin "\\b" is the regex \b ; Python raw regex wants the same, so just un-double the backslashes.
    return kotlin_literal_pieces.replace("\\\\", "\\")


def grab(name):
    m = re.search(r"val %s = Regex\(\s*(.*?)\s*(?:,\s*RegexOption\.IGNORE_CASE\s*,?\s*)?\)\n" % name, exp, re.S)
    assert m, name
    body = m.group(1)
    lits = re.findall(r'"((?:\\.|[^"\\])*)"', body)
    return pyre("".join(lits))


NAME = pyre(kt_string("NAME"))
END = pyre(kt_string("END"))
AMOUNT = re.compile(grab("AMOUNT"), re.I)
SKIP = re.compile(grab("SKIP"), re.I)
BANKISH = re.compile(grab("BANKISH"), re.I)
STRONG_DEBIT = re.compile(grab("STRONG_DEBIT"), re.I)
CREDIT = re.compile(grab("CREDIT"), re.I)
WEAK_DEBIT = re.compile(grab("WEAK_DEBIT"), re.I)
TO = re.compile(grab("TO").replace("$NAME", NAME).replace("$END", END), re.I)
FROM = re.compile(grab("FROM").replace("$NAME", NAME).replace("$END", END), re.I)
BY_VPA = re.compile(grab("BY_VPA").replace("$NAME", NAME).replace("$END", END), re.I)
BEFORE_CREDITED = re.compile(grab("BEFORE_CREDITED"), re.I)
NOT_A_PARTY = re.compile(grab("NOT_A_PARTY"), re.I)


def clean_party(raw):
    if raw is None:
        return ""
    p = re.sub(r"\s+", " ", raw).strip().strip(".-@")
    if len(p) < 3 or NOT_A_PARTY.search(p) or p.isdigit():
        return ""
    return p.upper()


def parse(address, body):
    if not any(ch.isalpha() for ch in address):
        return None
    if SKIP.search(body) or not BANKISH.search(body):
        return None
    m = AMOUNT.search(body)
    if not m:
        return None
    amount = float(m.group(1).replace(",", ""))
    if amount < 1.0 or amount > 1e8:
        return None
    if STRONG_DEBIT.search(body):
        debit = True
    elif CREDIT.search(body):
        debit = False
    elif WEAK_DEBIT.search(body):
        debit = True
    else:
        return None
    if debit:
        mm = TO.search(body)
        party = clean_party(mm.group(1) if mm else None) or clean_party((BEFORE_CREDITED.search(body) or [None, None])[1] if BEFORE_CREDITED.search(body) else None)
    else:
        mm = FROM.search(body)
        party = clean_party(mm.group(1) if mm else None)
        if not party:
            mb = BY_VPA.search(body)
            party = clean_party(mb.group(1) if mb else None)
    return (debit, amount, party)


# ---- translate helpers, same algorithm as M26Tools.kt ----
def nbytes(s):
    return len(s.encode("utf-8"))


def chunks(text, max_bytes=450):
    out, cur = [], []
    def flush():
        if cur:
            out.append("".join(cur)); cur.clear()
    for raw in re.split(r"(?<=[.!?।])\s+", text.strip()):
        s = raw.strip()
        while nbytes(s) > max_bytes:
            n = max_bytes // 3
            sp = s.rfind(" ", 0, n + 1)
            cut = n if sp < n // 2 else sp
            flush()
            out.append(s[:cut].strip())
            s = s[cut:].strip()
        if not s:
            continue
        if cur and nbytes("".join(cur)) + 1 + nbytes(s) > max_bytes:
            flush()
        if cur:
            cur.append(" ")
        cur.append(s)
    flush()
    return [c for c in out if c.strip()]


SCRIPT = [("DEVANAGARI", "hi"), ("BENGALI", "bn"), ("TAMIL", "ta"), ("TELUGU", "te"), ("GUJARATI", "gu"), ("GURMUKHI", "pa"),
          ("MALAYALAM", "ml"), ("KANNADA", "kn"), ("ARABIC", "ur"), ("CJK", "zh-cn"), ("HIRAGANA", "ja"), ("KATAKANA", "ja"),
          ("CYRILLIC", "ru")]


def detect(text):
    count = {}
    for ch in text:
        if not ch.isalpha():
            continue
        name = unicodedata.name(ch, "")
        lang = "en"
        for key, code in SCRIPT:
            if name.startswith(key):
                lang = code
                break
        count[lang] = count.get(lang, 0) + 1
    return max(count, key=count.get) if count else "en"


bad = 0


def check(label, ok, info=""):
    global bad
    if not ok:
        bad += 1
    print(("ok   " if ok else "FAIL ") + label + ("  " + info if info else ""))


# ---------------- SMS samples ----------------
SAMPLES = [
    ("AX-HDFCBK", "Rs.500.00 debited from a/c **1234 on 01-12-26 to VPA swiggy@icici (UPI Ref No 123456789012). Not you? Call 18002586161", (True, 500.0, "SWIGGY@ICICI")),
    ("ICICIB", "ICICI Bank Acct XX123 debited for Rs 1,250.00 on 01-Dec-26; RAMESH STORES credited. UPI:123456789012. Call 18002662 for dispute.", (True, 1250.0, "RAMESH STORES")),
    ("AXISBK", "Spent Card no. XX1234 INR 899.00 01-12-26 14:22:10 AMAZON PAY IN Avl Lmt INR 50000", (True, 899.0, "")),
    ("HDFCBK", "Rs.1,200.00 spent on HDFC Bank Card x1234 at AMAZON on 01-12-2026 Not you? Call 18002586161", (True, 1200.0, "AMAZON")),
    ("PAYTMB", "Paid Rs.120 to Chai Point from Paytm Balance. Updated Balance Rs 880. UPI txn id 12345", (True, 120.0, "CHAI POINT")),
    ("KOTAKB", "Sent Rs.3,000.00 from Kotak Bank AC X1234 to rahul@okaxis on 01-12-26.UPI Ref 12345. Not you? Call 1800", (True, 3000.0, "RAHUL@OKAXIS")),
    ("SBIINB", "Dear Customer, INR 15,000.00 credited to your A/c XX1234 on 01-12-26 by NEFT from ACME PVT LTD. Avl Bal INR 45,000.00", (False, 15000.0, "ACME PVT LTD")),
    ("HDFCBK", "Rs.800.00 credited to a/c **1234 on 01-12-26 by VPA friend@ybl (UPI Ref No 1234)", (False, 800.0, "FRIEND@YBL")),
    ("AMZNIN", "Refund of Rs.299.00 credited to your card ending 1234 by AMAZON", (False, 299.0, "")),
    ("SBIATM", "Rs.2,000.00 withdrawn from a/c XX1234 at ATM-SBI Bandra on 01-12-26 Avl Bal Rs 8,000", (True, 2000.0, "ATM-SBI BANDRA")),
    ("BOIIND", "INR 99 debited from card XX1234", (True, 99.0, "")),
    ("PHONEPE", "₹450 paid to Zomato using UPI from a/c XX1234", (True, 450.0, "ZOMATO")),
    ("AX-ICICIB", "Dear Customer, Rs 75.50 debited from a/c XX1234 at STARBUCKS on 02-12-26.", (True, 75.5, "STARBUCKS")),
    ("JD-SBIUPI", "A/c X1234 debited Rs.60.00 on 02Dec26 trf to RAJESH KUMAR Refno 998877", (True, 60.0, "RAJESH KUMAR")),
]
for addr, body, want in SAMPLES:
    got = parse(addr, body)
    check("parse: " + body[:55], got == want, "" if got == want else "got %r want %r" % (got, want))

NOTHING = [
    ("AX-HDFCBK", "Your OTP for txn of Rs.500 at AMAZON is 123456. Do not share it with anyone."),
    ("HDFCBK", "Your HDFC credit card statement: Total due Rs.12,500, minimum due Rs.625 on 10-Dec"),
    ("VK-LOANZ", "Get loan up to Rs.5,00,000 at 10.5% pre-approved! Click http://x.co/abc to apply"),
    ("+919876543210", "Rs.500 debited from a/c, are you at home?"),
    ("919876543210", "Rs.500 debited from a/c"),
    ("HDFCBK", "Txn of Rs.500 at AMAZON failed due to insufficient funds a/c"),
    ("SBIINB", "Avl Bal Rs.45,000 in a/c XX1234 as on 01-12-26"),
    ("ICICIB", "Rs 5,000 will be debited from your a/c XX1234 on 05-Dec for your EMI"),
    ("PAYTM", "Collect request of Rs.300 from RAHUL on UPI. Approve in app"),
    ("AXISBK", "Rs.999 reversed to your card XX1234"),
    ("MYNTRA", "Big sale! Get Rs.500 cashback on your order"),
    ("HDFCBK", "Rs.0.50 credited to a/c XX1234 (UPI verification)"),
]
for addr, body in NOTHING:
    check("skip: " + body[:55], parse(addr, body) is None)

# summary logic: totals add up and the top merchant wins
rows = [parse(a, b) for a, b, _ in SAMPLES]
rows = [r for r in rows if r]
spent = sum(r[1] for r in rows if r[0])
got = sum(r[1] for r in rows if not r[0])
check("totals: spent %.2f, received %.2f" % (spent, got), abs(spent - 9653.5) < 1e-6 and abs(got - 16099.0) < 1e-6)
tops = {}
for r in rows:
    if r[0] and r[2]:
        tops[r[2]] = tops.get(r[2], 0) + r[1]
check("top merchant is RAHUL@OKAXIS (3000)", max(tops, key=tops.get) == "RAHUL@OKAXIS")

# ---------------- translate helpers ----------------
check("detect Hindi", detect("आज मौसम बहुत अच्छा है") == "hi")
check("detect English", detect("The weather is nice today") == "en")
check("detect Tamil", detect("வணக்கம் நண்பா") == "ta")
check("detect Urdu (Arabic script)", detect("آپ کیسے ہیں") == "ur")
check("detect Chinese", detect("你好，世界") == "zh-cn")
check("detect Russian", detect("Привет, как дела?") == "ru")
check("detect mixed text takes the main script", detect("मैं kal Delhi जा रहा हूँ और वहाँ मीटिंग है") == "hi")
check("empty text is English", detect("123 !!") == "en")

short = "नमस्ते। आप कैसे हैं? मैं ठीक हूँ।"
check("short text stays in one chunk", chunks(short) == [short])
long_text = " ".join(["यह एक लंबा वाक्य है जिसे अनुवाद के लिए काटना पड़ेगा।"] * 30)
cs = chunks(long_text)
check("long text splits, each chunk <= 450 bytes", len(cs) > 1 and all(nbytes(c) <= 450 for c in cs), "%d chunks" % len(cs))
check("splitting loses no words", " ".join(cs).split() == long_text.split())
one_long = "word " * 300
cs = chunks(one_long)
check("one endless sentence is cut at spaces, <= 450 bytes", all(nbytes(c) <= 450 for c in cs) and " ".join(cs).split() == one_long.split(), "%d chunks" % len(cs))
check("no empty chunks", all(c.strip() for c in chunks("a. b. c.")))

# the Kotlin file mentions the same reserved routine names the relay knows
for n in ["good_night", "good_morning", "focus", "meeting", "movie", "reset", "custom"]:
    check("reserved routine name %s in M26Tools.kt" % n, '"%s"' % n in m26)

print("\n%s" % ("ALL OK" if not bad else "%d FAILED" % bad))
sys.exit(1 if bad else 0)
