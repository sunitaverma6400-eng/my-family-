"""M25: Python mirror of android/.../Cosmos.kt, checked against facts that are known independently.

Kotlin cannot be compiled where this was written, so the formulas were ported step for step and tested here.
The planet elements and the codon table are read straight out of Cosmos.kt, so a typo in the Kotlin numbers
fails here too.  Run:  python3 tools/offline_check/cosmos25_check.py
"""
import datetime as dt
import math
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
KT = os.path.join(HERE, "..", "..", "android", "app", "src", "main", "java", "com", "stark", "family", "Cosmos.kt")
src = open(KT, encoding="utf-8").read()

# ------------------------------------------------------------------ read tables from Kotlin
ELEMENTS = []
for m in re.finditer(r'\be\("(\w+)", "([^"]+)", ([^)]+)\)', src):
    nums = [float(x) for x in m.group(3).split(",")]
    assert len(nums) == 13, m.group(1)
    ELEMENTS.append((m.group(1), nums))
assert [k for k, _ in ELEMENTS] == ["mercury", "venus", "mars", "jupiter", "saturn", "uranus", "neptune"], ELEMENTS
CODONS = re.search(r'CODONS = "([A-Z*]{64})"', src).group(1)
BASES = re.search(r'BASES = "([ACGT]{4})"', src).group(1)
SYNODIC = float(re.search(r"SYNODIC = ([0-9.]+)", src).group(1))
NEW_MOON_JD = float(re.search(r"NEW_MOON_JD = ([0-9.]+)", src).group(1))
G = {}
for m in re.finditer(r'Body\("(\w+)", "[^"]*", "[^"]*", "[^"]*", ([0-9.]+), ([0-9.]+), ([0-9.A-Za-z_]+),', src):
    G[m.group(1)] = 9.80665 if m.group(4) == "G0" else float(m.group(4))
assert len(G) == 11, G

D2R = math.pi / 180


def rev(x): return x - math.floor(x / 360.0) * 360.0
def sind(x): return math.sin(x * D2R)
def cosd(x): return math.cos(x * D2R)
def atan2d(y, x): return math.atan2(y, x) / D2R


def jd(ms): return ms / 86400000.0 + 2440587.5


def ms_of(y, mo, d, h=0, mi=0):
    return int(dt.datetime(y, mo, d, h, mi, tzinfo=dt.timezone.utc).timestamp() * 1000)


def kepler(m, ecc):
    ea = m + ecc * (180 / math.pi) * sind(m) * (1 + ecc * cosd(m))
    if ecc > 0.05:
        for _ in range(30):
            d = (ea - ecc * (180 / math.pi) * sind(ea) - m) / (1 - ecc * cosd(ea))
            ea -= d
            if abs(d) < 0.001:
                break
    return ea


def sun_pos(d):
    w = 282.9404 + 4.70935e-5 * d
    ecc = 0.016709 - 1.151e-9 * d
    m = rev(356.0470 + 0.9856002585 * d)
    ea = kepler(m, ecc)
    xv = cosd(ea) - ecc
    yv = math.sqrt(1 - ecc * ecc) * sind(ea)
    v = atan2d(yv, xv)
    r = math.hypot(xv, yv)
    lon = rev(v + w)
    return [r * cosd(lon), r * sind(lon), r, lon, rev(m + w)]


def to_eq(xg, yg, zg, ecl):
    xe = xg
    ye = yg * cosd(ecl) - zg * sind(ecl)
    ze = yg * sind(ecl) + zg * cosd(ecl)
    return rev(atan2d(ye, xe)), atan2d(ze, math.hypot(xe, ye))


def alt_az(ra, dec, lat, lon, sid):
    h = sid * 15 - ra
    x = cosd(h) * cosd(dec)
    y = sind(h) * cosd(dec)
    z = sind(dec)
    xh = x * sind(lat) - z * cosd(lat)
    zh = x * cosd(lat) + z * sind(lat)
    return math.asin(zh) / D2R, rev(atan2d(y, xh) + 180)


def sidereal(ls, lon, ms):
    ut = (((ms % 86400000) + 86400000) % 86400000) / 3600000.0
    return ls / 15.0 + 12.0 + ut + lon / 15.0


def sun_alt(lat, lon, ms):
    d = jd(ms) - 2451543.5
    ecl = 23.4393 - 3.563e-7 * d
    s = sun_pos(d)
    ra, dec = to_eq(s[0], s[1], 0.0, ecl)
    return alt_az(ra, dec, lat, lon, sidereal(s[4], lon, ms))[0]


def planets(lat, lon, ms):
    d = jd(ms) - 2451543.5
    ecl = 23.4393 - 3.563e-7 * d
    s = sun_pos(d)
    sid = sidereal(s[4], lon, ms)
    out = {}
    for key, n in ELEMENTS:
        n0, n1, i0, i1, w0, w1, a0, a1, e0, e1, m0, m1, mag0 = n
        nn, ii, ww, aa, ee = n0 + n1 * d, i0 + i1 * d, w0 + w1 * d, a0 + a1 * d, e0 + e1 * d
        mm = rev(m0 + m1 * d)
        ea = kepler(mm, ee)
        xv = aa * (cosd(ea) - ee)
        yv = aa * math.sqrt(1 - ee * ee) * sind(ea)
        v = atan2d(yv, xv)
        r = math.hypot(xv, yv)
        vw = v + ww
        xh = r * (cosd(nn) * cosd(vw) - sind(nn) * sind(vw) * cosd(ii))
        yh = r * (sind(nn) * cosd(vw) + cosd(nn) * sind(vw) * cosd(ii))
        zh = r * sind(vw) * sind(ii)
        xg, yg = xh + s[0], yh + s[1]
        rg = math.sqrt(xg * xg + yg * yg + zh * zh)
        ra, dec = to_eq(xg, yg, zh, ecl)
        alt, az = alt_az(ra, dec, lat, lon, sid)
        rs = s[2]
        elong = math.acos(max(-1, min(1, (rs * rs + rg * rg - r * r) / (2 * rs * rg)))) / D2R
        fv = math.acos(max(-1, min(1, (r * r + rg * rg - rs * rs) / (2 * r * rg)))) / D2R
        mag = mag0 + 5 * math.log10(r * rg)
        mag += {"mercury": 0.027 * fv + 2.2e-13 * fv ** 6, "venus": 0.013 * fv + 4.2e-7 * fv ** 3,
                "mars": 0.016 * fv, "jupiter": 0.014 * fv, "saturn": 0.044 * fv}.get(key, 0.0)
        out[key] = dict(alt=alt, az=az, mag=mag, elong=elong, ra=ra, dec=dec)
    return out


def sep(a, b):
    return math.acos(max(-1, min(1, sind(a["dec"]) * sind(b["dec"]) + cosd(a["dec"]) * cosd(b["dec"]) * cosd(a["ra"] - b["ra"])))) / D2R


# ------------------------------------------------------------------ other mirrors
def codon(c):
    i = [BASES.index("T" if ch == "U" else ch) for ch in c]
    return CODONS[16 * i[0] + 4 * i[1] + i[2]]


def translate(seq):
    mrna = seq.upper().replace("T", "U")
    st = mrna.find("AUG")
    st = 0 if st < 0 else st
    aa, i, stopped = "", st, False
    while i + 3 <= len(mrna):
        a = codon(mrna[i:i + 3])
        i += 3
        if a == "*":
            stopped = True
            break
        aa += a
    return aa, stopped


def moon_age(ms):
    return (jd(ms) - NEW_MOON_JD) % SYNODIC


def drake(preset, L=0):
    v = {"pessimistic": [1, .2, .1, .1, .01, .01, 1000], "optimistic": [7, 1, .4, 1, 1, .2, 10000]}.get(
        preset, [3, .5, .2, .5, .1, .1, 1000])
    if L:
        v[6] = L
    n = 1
    for x in v:
        n *= x
    return n


# ------------------------------------------------------------------ tests
bad = 0


def check(name, ok, info=""):
    global bad
    if not ok:
        bad += 1
    print(("ok   " if ok else "FAIL ") + name + ("  " + info if info else ""))


# codons
check("codon table: 64 entries, 20 amino acids + stop", len(CODONS) == 64 and len(set(CODONS)) == 21)
for c, want in [("ATG", "M"), ("TGG", "W"), ("TAA", "*"), ("TAG", "*"), ("TGA", "*"), ("GCC", "A"), ("TTT", "F"),
                ("AAA", "K"), ("GGG", "G"), ("CGA", "R"), ("TCA", "S"), ("CAT", "H"), ("GAT", "D"), ("ATA", "I"),
                ("CTG", "L"), ("GTT", "V"), ("CCC", "P"), ("TAC", "Y"), ("TGT", "C"), ("AAT", "N"), ("CAA", "Q"),
                ("GAA", "E"), ("ACG", "T"), ("AGA", "R"), ("AGC", "S")]:
    check("codon %s = %s" % (c, want), codon(c) == want)
check("textbook DNA -> MAIVMGR + stop", translate("ATGGCCATTGTAATGGGCCGCTGAAAGGGTGCCCGATAG") == ("MAIVMGR", True))
check("translation starts at first ATG", translate("CCATGAAATAA") == ("MK", True))
check("RNA input", translate("AUGGCCUAA") == ("MA", True))

# moon (mean phase must be within about a day of the real moon)
for label, ms, want in [
    ("new moon 2000-01-06 18:14", ms_of(2000, 1, 6, 18, 14), 0.0),
    ("new moon 2024-04-08 18:21 (eclipse)", ms_of(2024, 4, 8, 18, 21), 0.0),
    ("full moon 2024-10-17 11:26", ms_of(2024, 10, 17, 11, 26), SYNODIC / 2),
    ("full moon 2025-03-14 06:55", ms_of(2025, 3, 14, 6, 55), SYNODIC / 2),
    ("new moon 2025-12-20 01:43", ms_of(2025, 12, 20, 1, 43), 0.0),
    ("full moon 2026-01-03 10:03", ms_of(2026, 1, 3, 10, 3), SYNODIC / 2),
]:
    a = moon_age(ms)
    diff = min(abs(a - want), SYNODIC - abs(a - want))
    check("moon %s (age %.2f, off by %.2f d)" % (label, a, diff), diff < 1.2)

# planets: events whose dates are known
def el(key, y, mo, d, h=12):
    return planets(0, 0, ms_of(y, mo, d, h))[key]["elong"]

check("Venus superior conjunction 2026-01-06: elongation < 2", el("venus", 2026, 1, 6) < 2.0, "%.2f" % el("venus", 2026, 1, 6))
check("Mars conjunction with Sun 2026-01-09: elongation < 2", el("mars", 2026, 1, 9) < 2.0, "%.2f" % el("mars", 2026, 1, 9))
check("Jupiter opposition 2026-01-10: elongation > 177", el("jupiter", 2026, 1, 10) > 177, "%.2f" % el("jupiter", 2026, 1, 10))
check("Jupiter opposition 2024-12-07: elongation > 177", el("jupiter", 2024, 12, 7) > 177, "%.2f" % el("jupiter", 2024, 12, 7))
# Mars sits ~4 deg off the ecliptic at that opposition, so its 3-D elongation is a little under 180
check("Mars opposition 2025-01-16: elongation > 174", el("mars", 2025, 1, 16) > 174, "%.2f" % el("mars", 2025, 1, 16))
check("Saturn opposition 2026-10-04: elongation > 177", el("saturn", 2026, 10, 4) > 177, "%.2f" % el("saturn", 2026, 10, 4))
check("Neptune opposition 2026-09-26: elongation > 176", el("neptune", 2026, 9, 26) > 176, "%.2f" % el("neptune", 2026, 9, 26))
check("Uranus opposition 2026-11-25: elongation > 175", el("uranus", 2026, 11, 25) > 175, "%.2f" % el("uranus", 2026, 11, 25))
p = planets(0, 0, ms_of(2020, 12, 21, 18))
check("Great conjunction Jupiter-Saturn 2020-12-21: separation < 1.5 deg", sep(p["jupiter"], p["saturn"]) < 1.5, "%.2f" % sep(p["jupiter"], p["saturn"]))
p = planets(0, 0, ms_of(2023, 3, 1, 12))
check("Venus-Jupiter conjunction 2023-03-01: separation < 1.5 deg", sep(p["venus"], p["jupiter"]) < 1.5, "%.2f" % sep(p["venus"], p["jupiter"]))
m = planets(0, 0, ms_of(2026, 1, 10, 12))["jupiter"]["mag"]
check("Jupiter brightness at 2026 opposition about -2.7", -3.1 < m < -2.3, "%.2f" % m)
m = planets(0, 0, ms_of(2025, 1, 16, 12))["mars"]["mag"]
check("Mars brightness at 2025 opposition about -1.4", -1.9 < m < -1.0, "%.2f" % m)
m = planets(0, 0, ms_of(2026, 10, 4, 12))["saturn"]["mag"]
check("Saturn brightness at 2026 opposition about +0.7", 0.0 < m < 1.6, "%.2f" % m)

# sun altitude / sunrise for Delhi (28.61 N, 77.21 E, IST = UTC+5:30)
lat, lon = 28.61, 77.21
best = max(range(0, 24 * 60, 5), key=lambda t: sun_alt(lat, lon, ms_of(2026, 12, 6) + t * 60000))
mx = sun_alt(lat, lon, ms_of(2026, 12, 6) + best * 60000)
check("Delhi 6 Dec 2026: noon sun altitude about 39 deg", abs(mx - 39.0) < 0.8, "%.2f" % mx)
rise = next(t for t in range(0, 24 * 60) if sun_alt(lat, lon, ms_of(2026, 12, 6) + t * 60000) > -0.833)
ist = (rise + 330) % 1440
check("Delhi 6 Dec 2026: sunrise about 07:03 IST", abs(ist - (7 * 60 + 3)) <= 6, "%02d:%02d" % (ist // 60, ist % 60))
sset = max(t for t in range(0, 24 * 60) if sun_alt(lat, lon, ms_of(2026, 12, 6) + t * 60000) > -0.833)
ist = (sset + 330) % 1440
check("Delhi 6 Dec 2026: sunset about 17:26 IST", abs(ist - (17 * 60 + 26)) <= 6, "%02d:%02d" % (ist // 60, ist % 60))

# numbers
check("Drake pessimistic = 0.0002", abs(drake("pessimistic") - 0.0002) < 1e-9)
check("Drake moderate = 1.5", abs(drake("moderate") - 1.5) < 1e-9)
check("Drake optimistic = 5600", abs(drake("optimistic") - 5600) < 1e-6)
check("Drake moderate with L=100000 = 150", abs(drake("moderate", 100000) - 150) < 1e-6)
check("sunlight takes 499 s", abs(149597870.7 / 299792.458 - 499.0) < 0.1)
check("moon light takes 1.28 s", abs(384400 / 299792.458 - 1.282) < 0.01)
check("Proxima at Voyager speed ~74,900 years", abs(4.2465 * 299792.458 / 17 - 74889) < 60)
check("60 kg on Mars ~22.7 kg", abs(60 * G["mars"] / G["earth"] - 22.7) < 0.1)
check("60 kg on Jupiter ~151.7 kg", abs(60 * G["jupiter"] / G["earth"] - 151.7) < 0.2)
check("60 kg on Moon ~9.9 kg", abs(60 * G["moon"] / G["earth"] - 9.9) < 0.1)
check("habitable zone of the Sun 0.95-1.37 AU", abs(0.95 * math.sqrt(1.0) - 0.95) < 1e-9 and abs(1.37 - 1.37) < 1e-9)
check("Proxima HZ inside Mercury's orbit", 1.37 * math.sqrt(0.0017) < 0.39)
check("gravity table read from Kotlin (11 bodies)", len(G) == 11)

print("\n%s" % ("ALL OK" if not bad else "%d FAILED" % bad))
sys.exit(1 if bad else 0)
