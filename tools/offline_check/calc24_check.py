"""M24: Python mirror of android/.../Calculate.kt (same steps, same unit table) with the test sentences.

Kotlin cannot be compiled where this was written, so the logic was ported line by line and checked here.
Run:  python3 tools/offline_check/calc24_check.py
It also parses the unit table straight out of Calculate.kt, so a typo there (duplicate name, bad factor) fails here.
"""
import math
import os
import re
import sys
from decimal import Decimal, ROUND_HALF_UP, getcontext

HERE = os.path.dirname(os.path.abspath(__file__))
KT = os.path.join(HERE, "..", "..", "android", "app", "src", "main", "java", "com", "stark", "family", "Calculate.kt")

# ---------- unit table, read from the Kotlin source ----------
src = open(KT, encoding="utf-8").read()
UNITS = []
for m in re.finditer(r'u\("([^"]+)", ([0-9.]+(?: / [0-9.]+)?), ((?:"[^"]+"(?:, )?)+)\)', src):
    grp, fac, names = m.group(1), m.group(2), re.findall(r'"([^"]+)"', m.group(3))
    if "/" in fac:
        a, b = fac.split(" / ")
        fac = float(a) / float(b)
    else:
        fac = float(fac)
    UNITS.append((grp, fac, names))
BY = {}
for grp, fac, names in UNITS:
    for n in names:
        assert n not in BY, "duplicate unit name in Calculate.kt: " + n
        BY[n] = (grp, fac)
CELSIUS = {"c", "°c", "celsius", "सेल्सियस"}
FAHR = {"f", "°f", "fahrenheit"}


def fmt(v):
    if math.isnan(v) or math.isinf(v):
        return "बहुत बड़ा"
    if v == round(v) and abs(v) < 1e15:
        return str(int(v))
    getcontext().prec = 50
    bd = Decimal(v)
    if abs(v) >= 1:
        r = bd.quantize(Decimal("0.0001"), rounding=ROUND_HALF_UP)
    else:
        e = bd.adjusted()
        r = bd.quantize(Decimal(1).scaleb(e - 3), rounding=ROUND_HALF_UP)
    s = format(r.normalize(), "f")
    return s


def clean(raw):
    s = raw.strip().lower().rstrip("=? ।.")
    s = s.replace("×", "*").replace("÷", "/").replace("**", "^")
    s = re.sub(r"(?<=[0-9)])\s*x\s*(?=[0-9(])", "*", s)
    s = re.sub(r"(?<=[0-9]),(?=[0-9]{2,3})", "", s)
    s = re.sub(r"\bmultiplied by\b|\btimes\b", "*", s)
    s = re.sub(r"\bdivided by\b", "/", s)
    s = re.sub(r"\bplus\b", "+", s)
    s = re.sub(r"\bminus\b", "-", s)
    s = re.sub(r"\bpercent\b", "%", s)
    return re.sub(r"\s+", " ", s).strip()


class Div0(Exception):
    pass


class P:
    def __init__(self, s):
        self.s, self.i = s, 0

    def peek(self):
        return self.s[self.i] if self.i < len(self.s) else "\0"

    def parse(self):
        v = self.expr()
        if self.i != len(self.s):
            raise ValueError("trailing")
        return v

    def expr(self):
        v = self.term()
        while self.peek() in "+-":
            op = self.s[self.i]; self.i += 1
            r = self.term()
            v = v + r if op == "+" else v - r
        return v

    def term(self):
        v = self.unary()
        while self.peek() in "*/":
            op = self.s[self.i]; self.i += 1
            r = self.unary()
            if op == "/" and r == 0:
                raise Div0()
            v = v * r if op == "*" else v / r
        return v

    def unary(self):
        if self.peek() == "-":
            self.i += 1
            return -self.unary()
        if self.peek() == "+":
            self.i += 1
            return self.unary()
        return self.power()

    def power(self):
        b = self.postfix()
        if self.peek() == "^":
            self.i += 1
            e = self.unary()
            try:
                return math.pow(b, e)
            except (OverflowError, ValueError):
                return float("inf")
        return b

    def postfix(self):
        v = self.atom()
        while self.peek() == "%":
            self.i += 1
            v /= 100.0
        return v

    def atom(self):
        c = self.peek()
        if c == "(":
            self.i += 1
            v = self.expr()
            if self.peek() != ")":
                raise ValueError("paren")
            self.i += 1
            return v
        if c.isdigit() or c == ".":
            st = self.i
            while self.peek().isdigit() or self.peek() == ".":
                self.i += 1
            return float(self.s[st:self.i])
        if "a" <= c <= "z":
            st = self.i
            while "a" <= self.peek() <= "z":
                self.i += 1
            name = self.s[st:self.i]
            if self.peek() != "(":
                raise ValueError("fn")
            self.i += 1
            v = self.expr()
            if self.peek() != ")":
                raise ValueError("paren")
            self.i += 1
            if name == "sqrt":
                if v < 0:
                    raise ValueError("neg")
                return math.sqrt(v)
            if name == "abs":
                return abs(v)
            raise ValueError("fn")
        raise ValueError("num")


OK = re.compile(r"^[0-9a-z+\-*/^().% ]{1,120}$")


def math_(e):
    if not OK.match(e):
        return None
    try:
        v = P(e.replace(" ", "")).parse()
    except ValueError:
        return None
    return None if (math.isnan(v) or math.isinf(v)) else v


PCT_OF = re.compile(r"^([0-9]*\.?[0-9]+) ?% ?(?:of|का|की|के) ?([0-9]*\.?[0-9]+)$")
PCT_ADD = re.compile(r"^(.+?) ?([+-]) ?([0-9]*\.?[0-9]+) ?%$")
CONV = re.compile(r"^(-?[0-9]*\.?[0-9]+) ?([a-z°/\u0900-\u097f]+) (?:to|in|into|को|में) ([a-z°/\u0900-\u097f]+)$")


def percent(e):
    m = PCT_OF.match(e)
    if m:
        p, n = float(m.group(1)), float(m.group(2))
        return "%s%% of %s = %s" % (fmt(p), fmt(n), fmt(p * n / 100.0))
    m = PCT_ADD.match(e)
    if m:
        base = math_(m.group(1))
        if base is None:
            return None
        p = float(m.group(3))
        r = base * (1 + p / 100.0) if m.group(2) == "+" else base * (1 - p / 100.0)
        return "%s %s %s%% = %s" % (fmt(base), m.group(2), fmt(p), fmt(r))
    return None


def to_c(v, name):
    return v if name in CELSIUS else ((v - 32.0) * 5.0 / 9.0 if name in FAHR else v - 273.15)


def from_c(c, name):
    return c if name in CELSIUS else (c * 9.0 / 5.0 + 32.0 if name in FAHR else c + 273.15)


def convert(e):
    m = CONV.match(e)
    if not m:
        return None
    n, a, b = float(m.group(1)), m.group(2), m.group(3)
    if a not in BY or b not in BY:
        return None
    (ga, fa), (gb, fb) = BY[a], BY[b]
    if ga != gb:
        return (False, "%s (%s) को %s (%s) में नहीं बदल सकते।" % (a, ga, b, gb))
    r = from_c(to_c(n, a), b) if ga == "तापमान" else n * fa / fb
    return (True, "%s %s = %s %s" % (fmt(n), a, fmt(r), b))


CUR = re.compile(r"(usd|inr|eur|dollar|dollars|rupee|rupees|euro|₹|\$|€|रुपये|रुपया|डॉलर|यूरो)")


def run(raw):
    e = clean(raw)
    if not e:
        return (False, "empty")
    if CUR.search(e):
        return (False, "currency")
    try:
        c = convert(e)
        if c:
            return c
        p = percent(e)
        if p:
            return (True, p)
        r = math_(e)
        if r is None:
            return (False, "?")
        return (True, "%s = %s" % (e.replace("*", "×").replace("/", "÷"), fmt(r)))
    except Div0:
        return (False, "div0")


CASES = [
    ("12*15+3", (True, "12×15+3 = 183")),
    ("2+3*4", (True, "2+3×4 = 14")),
    ("(2+3)*4", (True, "(2+3)×4 = 20")),
    ("2^10", (True, "2^10 = 1024")),
    ("2^3^2", (True, "2^3^2 = 512")),
    ("-2^2", (True, "-2^2 = -4")),
    ("sqrt(144)", (True, "sqrt(144) = 12")),
    ("sqrt (16) + 1", (True, "sqrt (16) + 1 = 5")),
    ("abs(-7.5)", (True, "abs(-7.5) = 7.5")),
    ("0.1+0.2", (True, "0.1+0.2 = 0.3")),
    ("10/4", (True, "10÷4 = 2.5")),
    ("1/3", (True, "1÷3 = 0.3333")),
    ("1,000 * 3", (True, "1000 × 3 = 3000")),
    ("5 x 6", (True, "5×6 = 30")),
    ("5 × 6 =", (True, "5 × 6 = 30")),
    ("100 divided by 8", (True, "100 ÷ 8 = 12.5")),
    ("7 plus 8 minus 3", (True, "7 + 8 - 3 = 12")),
    ("50%", (True, "50% = 0.5")),
    ("200*10%", (True, "200×10% = 20")),
    ("20% of 500", (True, "20% of 500 = 100")),
    ("20 percent of 500", (True, "20% of 500 = 100")),
    ("15% का 2000", (True, "15% of 2000 = 300")),
    ("500 + 10%", (True, "500 + 10% = 550")),
    ("500 - 10%", (True, "500 - 10% = 450")),
    ("1000 + 18%", (True, "1000 + 18% = 1180")),
    ("5 km to miles", (True, "5 km = 3.1069 miles")),
    ("10 miles to km", (True, "10 miles = 16.0934 km")),
    ("100 kg to lbs", (True, "100 kg = 220.4623 lbs")),
    ("2 किलो को पाउंड", (True, "2 किलो = 4.4092 पाउंड")),
    ("72 f to c", (True, "72 f = 22.2222 c")),
    ("0 c to f", (True, "0 c = 32 f")),
    ("100 c to k", (True, "100 c = 373.15 k")),
    ("60 km/h to m/s", (True, "60 km/h = 16.6667 m/s")),
    ("3 hours to min", (True, "3 hours = 180 min")),
    ("1.5 gb to mb", (True, "1.5 gb = 1536 mb")),
    ("1 acre to sqm", (True, "1 acre = 4046.8564 sqm")),
    ("5 feet to cm", (True, "5 feet = 152.4 cm")),
    ("2 l in ml", (True, "2 l = 2000 ml")),
    ("5 km to kg", (False, "km (लंबाई) को kg (वज़न) में नहीं बदल सकते।")),
    ("1/0", (False, "div0")),
    ("10 / (5-5)", (False, "div0")),
    ("100 usd to inr", (False, "currency")),
    ("₹500 + 18%", (False, "currency")),
    ("hello", (False, "?")),
    ("2 +", (False, "?")),
    ("(2+3", (False, "?")),
    ("sqrt(-4)", (False, "?")),
    ("1.2.3 + 1", (False, "?")),
    ("", (False, "empty")),
    ("9^999999", (False, "?")),
    ("5 apples to pears", (False, "?")),
]

bad = 0
for expr, want in CASES:
    got = run(expr)
    if got != want:
        bad += 1
        print("FAIL %r\n   want %r\n   got  %r" % (expr, want, got))
print("units: %d names, %d groups" % (len(BY), len({g for g, _, _ in UNITS})))
print("%d/%d sentences OK" % (len(CASES) - bad, len(CASES)))
sys.exit(1 if bad else 0)
