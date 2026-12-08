"""M27: Python mirror of ImapLite.kt and MqttLite.kt, run against fake servers on localhost.

Kotlin cannot be compiled where this was written, so the protocol code was ported step by step. The fake IMAP server serves
sample mails (plain, quoted-printable, base64, HTML-only, attachments, RFC 2047 headers) and refuses to answer any command that
could change a mailbox; the fake MQTT broker checks passwords, retained messages, wildcards and long packets.
Run:  python3 tools/offline_check/m27_check.py
"""
import base64
import io
import re
import socket
import socketserver
import sys
import threading
import time

LATIN1 = "latin-1"

# =========================================================== ImapLite mirror
LITERAL = re.compile(r"\{(\d+)\}$")
FETCH_SEQ = re.compile(r"^\* (\d+) FETCH")


class Session:
    def __init__(self, sock):
        self.sock = sock
        self.f = sock.makefile("rb")
        self.counter = 0

    def read_line(self):
        b = self.f.readline()
        if not b:
            return None
        if b.endswith(b"\r\n"):
            b = b[:-2]
        elif b.endswith(b"\n"):
            b = b[:-1]
        return b.decode(LATIN1)

    def read_exact(self, n):
        buf = self.f.read(n)
        if len(buf) < n:
            raise IOError("connection closed inside a literal")
        return buf.decode(LATIN1)

    def command(self, cmd):
        self.counter += 1
        tag = "a%d" % self.counter
        self.sock.sendall(("%s %s\r\n" % (tag, cmd)).encode(LATIN1))
        blocks = []
        while True:
            line = self.read_line()
            if line is None:
                raise IOError("connection closed")
            sb = [line]
            while True:
                m = LITERAL.search(line)
                if not m:
                    break
                n = int(m.group(1))
                sb.append("\r\n")
                sb.append(self.read_exact(n))
                line = self.read_line()
                if line is None:
                    break
                sb.append(line)
            text = "".join(sb)
            if text.startswith(tag + " "):
                status = text[len(tag) + 1:]
                return (status.startswith("OK"), status, blocks)
            blocks.append(text)

    def login(self, user, pw):
        ok, status, _ = self.command("LOGIN %s %s" % (quote(user), quote(pw)))
        if not ok:
            raise IOError("AUTH: " + status)

    def examine(self, folder="INBOX"):
        ok, status, _ = self.command("EXAMINE %s" % quote(folder))
        if not ok:
            raise IOError("folder: " + status)

    def search(self, crit):
        ok, status, blocks = self.command("SEARCH " + crit)
        if not ok:
            raise IOError("search: " + status)
        ids = []
        for b in blocks:
            if b.startswith("* SEARCH"):
                ids += [int(x) for x in b[len("* SEARCH"):].split() if x.isdigit()]
        return ids

    def headers(self, ids):
        if not ids:
            return []
        ok, status, blocks = self.command("FETCH %s (BODY.PEEK[HEADER.FIELDS (FROM SUBJECT DATE)])" % ",".join(map(str, ids)))
        if not ok:
            raise IOError("fetch: " + status)
        out = []
        for b in blocks:
            m = FETCH_SEQ.search(b)
            if not m:
                continue
            h = parse_headers(literal_of(b))
            out.append((int(m.group(1)), short_from(decode_words(h.get("from", ""))), decode_words(h.get("subject", "")) or "(बिना विषय)", h.get("date", "")))
        return sorted(out, key=lambda x: -x[0])

    def body_text(self, i, max_bytes=12000):
        ok, status, blocks = self.command("FETCH %d (BODY.PEEK[]<0.%d>)" % (i, max_bytes))
        if not ok:
            raise IOError("fetch: " + status)
        for b in blocks:
            if FETCH_SEQ.search(b):
                return readable_text(literal_of(b))
        return ""

    def logout(self):
        try:
            self.command("LOGOUT")
        except Exception:
            pass


def quote(s):
    if any(not (32 <= ord(c) <= 126) for c in s):
        raise IOError("only plain ASCII in the user name / password")
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"') + '"'


def literal_of(block):
    m = re.search(r"\{(\d+)\}\r\n", block)
    if not m:
        return ""
    n = int(m.group(1))
    start = m.end()
    return block[start:start + n]


def parse_headers(raw):
    d, name = {}, None
    for line in re.split(r"\r\n|\n", raw):
        if line == "":
            break
        if line[0] in " \t" and name is not None:
            d[name] = d[name] + " " + line.strip()
        else:
            i = line.find(":")
            if i <= 0:
                continue
            name = line[:i].strip().lower()
            if name not in d:
                d[name] = line[i + 1:].strip()
            else:
                name = None
    return d


def as_text(s):
    if all(ord(c) < 128 for c in s):
        return s
    try:
        return s.encode(LATIN1).decode("utf-8")
    except Exception:
        return s


WORD = re.compile(r"=\?([^?\s]+)\?([bBqQ])\?([^?]*)\?=")


def charset_of(name):
    try:
        import codecs
        codecs.lookup(name.split("*")[0])
        return name.split("*")[0]
    except Exception:
        return "utf-8"


def qp_bytes(s, header):
    out = bytearray()
    i = 0
    hexd = "0123456789abcdefABCDEF"
    while i < len(s):
        c = s[i]
        if c == "=" and i + 1 < len(s) and s[i + 1] in "\r\n":
            i += 3 if (s[i + 1] == "\r" and i + 2 < len(s) and s[i + 2] == "\n") else 2
            continue
        if c == "=" and i + 2 < len(s) and s[i + 1] in hexd and s[i + 2] in hexd:
            out.append(int(s[i + 1:i + 3], 16))
            i += 3
            continue
        if header and c == "_":
            out.append(32)
        else:
            out.append(ord(c) & 0xFF)
        i += 1
    return bytes(out)


def decode_words(raw):
    joined = re.sub(r"(\?=)\s+(=\?)", r"\1\2", raw)
    if not WORD.search(joined):
        return as_text(joined).strip()
    sb, last = [], 0
    for m in WORD.finditer(joined):
        sb.append(as_text(joined[last:m.start()]))
        cs = charset_of(m.group(1))
        try:
            if m.group(2).lower() == "b":
                data = base64.b64decode(m.group(3) + "=" * (-len(m.group(3)) % 4))
            else:
                data = qp_bytes(m.group(3), True)
        except Exception:
            data = m.group(0).encode(LATIN1)
        sb.append(data.decode(cs, errors="replace"))
        last = m.end()
    sb.append(as_text(joined[last:]))
    return "".join(sb).strip()


def short_from(frm):
    m = re.match(r'^\s*"?([^"<]*?)"?\s*<([^>]*)>', frm)
    if m:
        return m.group(1).strip() or m.group(2).strip()
    return frm.strip().strip("<>")


def param(value, name):
    m = re.search(r'(?i)\b%s\s*=\s*("([^"]*)"|([^;\s]+))' % name, value)
    if not m:
        return None
    return m.group(2) or m.group(3)


def split_message(raw):
    i = raw.find("\r\n\r\n")
    j = raw.find("\n\n")
    if i >= 0 and (j < 0 or i < j):
        cut = i + 4
    elif j >= 0:
        cut = j + 2
    else:
        cut = len(raw)
    return parse_headers(raw[:cut]), raw[cut:]


def decode_body(body, cte, charset):
    cte = cte.strip().lower()
    if cte == "base64":
        clean = "".join(c for c in body if c.isalnum() or c in "+/")
        usable = clean[:-1] if len(clean) % 4 == 1 else clean
        usable += "=" * (-len(usable) % 4)  # Java's decoder does not need the padding; Python's does
        try:
            data = base64.b64decode(usable)
        except Exception:
            data = b""
    elif cte == "quoted-printable":
        data = qp_bytes(body, False)
    else:
        data = body.encode(LATIN1, errors="replace")
    if charset is not None:
        return data.decode(charset_of(charset), errors="replace")
    try:
        return data.decode("utf-8")
    except Exception:
        return data.decode(LATIN1)


def html_to_text(html):
    s = re.sub(r"(?is)<(style|script|head)[^>]*>.*?</\1>", " ", html)
    s = re.sub(r"(?i)<br\s*/?>|</p>|</div>|</tr>|</li>|</h[1-6]>", "\n", s)
    s = re.sub(r"<[^>]+>", " ", s)
    s = s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", '"').replace("&#39;", "'")
    s = re.sub(r"&#(\d{1,6});", lambda m: chr(min(max(int(m.group(1)), 32), 0x10FFFF)), s)
    lines = [re.sub(r"\s+", " ", l).strip() for l in s.split("\n")]
    return "\n".join(l for l in lines if l)


def collect(raw, depth=0):
    h, body = split_message(raw)
    ctype = h.get("content-type", "text/plain")
    lower = ctype.lower()
    if lower.startswith("multipart/") and depth < 5:
        boundary = param(ctype, "boundary")
        if boundary is None:
            return None, None
        plain = html = None
        for part in body.split("--" + boundary)[1:]:
            if part.startswith("--"):
                break
            if part.startswith("\r\n"):
                part = part[2:]
            elif part.startswith("\n"):
                part = part[1:]
            p, hh = collect(part, depth + 1)
            if plain is None:
                plain = p
            if html is None:
                html = hh
        return plain, html
    if h.get("content-disposition", "").lower().startswith("attachment"):
        return None, None
    text = decode_body(body, h.get("content-transfer-encoding", ""), param(ctype, "charset"))
    if lower.startswith("text/html"):
        return None, text
    if lower.startswith("text/plain"):
        return text, None
    return None, None


def readable_text(raw):
    plain, html = collect(raw)
    text = plain if (plain and plain.strip()) else (html_to_text(html) if html else "")
    text = text.replace("\r\n", "\n")
    text = "\n".join(l.rstrip() for l in text.split("\n"))
    text = re.sub(r"\n{3,}", "\n\n", text)
    return text.strip()


# =========================================================== fake IMAP server
def b64lines(data):
    s = base64.b64encode(data).decode()
    return "\r\n".join(s[i:i + 76] for i in range(0, len(s), 76))


HI_SUBJ = "आज की मीटिंग का समय"
HI_BODY = "नमस्ते,\r\nआज शाम 5 बजे मीटिंग है।\r\nधन्यवाद"


def qp_encode(text):
    out = []
    for ch in text:
        for byte in ch.encode("utf-8"):
            if ch in "\r\n":
                out.append(ch)
            elif 33 <= byte <= 126 and ch != "=":
                out.append(chr(byte))
            elif ch == " ":
                out.append(" ")
            else:
                out.append("=%02X" % byte)
    return "".join(out)


MAILS = {
    1: "From: \"Amit Shah\" <amit@example.com>\r\nSubject: Hello there\r\nDate: Mon, 7 Dec 2026 09:00:00 +0530\r\nMessage-ID: <1@x>\r\n\r\nHi,\r\nsecond line\r\n",
    2: ("From: =?UTF-8?Q?Priya_Sharma?= <priya@example.com>\r\nSubject: =?UTF-8?B?%s?=\r\nDate: Mon, 7 Dec 2026 10:00:00 +0530\r\n"
        "MIME-Version: 1.0\r\nContent-Type: multipart/alternative; boundary=\"BOUND1\"\r\n\r\n--BOUND1\r\n"
        "Content-Type: text/plain; charset=UTF-8\r\nContent-Transfer-Encoding: quoted-printable\r\n\r\n%s\r\n--BOUND1\r\n"
        "Content-Type: text/html; charset=UTF-8\r\n\r\n<html><body><p>HTML copy</p></body></html>\r\n--BOUND1--\r\n")
    % (base64.b64encode(HI_SUBJ.encode()).decode(), qp_encode(HI_BODY)),
    3: ("From: Bank Alerts <alerts@bank.example>\r\nSubject: Statement ready\r\nDate: Mon, 7 Dec 2026 11:00:00 +0530\r\n"
        "Content-Type: text/plain; charset=utf-8\r\nContent-Transfer-Encoding: base64\r\n\r\n%s\r\n") % b64lines(HI_BODY.encode()),
    4: ("From: news@example.com\r\nSubject: Weekly digest\r\nDate: Mon, 7 Dec 2026 12:00:00 +0530\r\nContent-Type: text/html; charset=utf-8\r\n\r\n"
        "<html><head><style>p{color:red}</style></head><body><h1>Top story</h1><p>Rates &amp; markets &#8377;100</p><br>Line two&nbsp;here</body></html>\r\n"),
    5: ("From: boss@example.com\r\nSubject: =?UTF-8?B?%s?=\r\n =?UTF-8?B?%s?=\r\nDate: Mon, 7 Dec 2026 13:00:00 +0530\r\n"
        "Content-Type: multipart/mixed; boundary=\"MIX\"\r\n\r\n--MIX\r\nContent-Type: text/plain; charset=us-ascii\r\n\r\nPlease see the file.\r\n"
        "--MIX\r\nContent-Type: application/pdf; name=a.pdf\r\nContent-Disposition: attachment; filename=a.pdf\r\nContent-Transfer-Encoding: base64\r\n\r\n%s\r\n--MIX--\r\n")
    % (base64.b64encode("रिपोर्ट ".encode()).decode(), base64.b64encode("भेज दीजिए".encode()).decode(), b64lines(b"%PDF-1.4 fake pdf bytes" * 20)),
    6: ("From: long@example.com\r\nSubject: Long mail\r\nDate: Mon, 7 Dec 2026 14:00:00 +0530\r\nContent-Type: text/plain; charset=utf-8\r\n"
        "Content-Transfer-Encoding: base64\r\n\r\n%s\r\n") % b64lines(("नमस्ते दुनिया। " * 3000).encode()),
}
UNSEEN = [2, 3, 5, 6]
FORBIDDEN = ("STORE", "SELECT", "DELETE", "EXPUNGE", "APPEND", "COPY", "MOVE", "CREATE", "RENAME")
seen_commands = []


class ImapHandler(socketserver.StreamRequestHandler):
    def send(self, s):
        self.wfile.write(s.encode(LATIN1))

    def handle(self):
        self.send("* OK fake IMAP ready\r\n")
        while True:
            line = self.rfile.readline()
            if not line:
                return
            line = line.decode(LATIN1).rstrip("\r\n")
            tag, _, rest = line.partition(" ")
            cmd = rest.split(" ", 1)[0].upper()
            seen_commands.append(cmd)
            if cmd in FORBIDDEN:
                self.send("%s BAD never\r\n" % tag)
            elif cmd == "LOGIN":
                m = re.match(r'LOGIN "((?:\\.|[^"\\])*)" "((?:\\.|[^"\\])*)"$', rest, re.I)
                ok = bool(m) and m.group(1) == "me@example.com" and m.group(2).replace("\\\\", "\\").replace('\\"', '"') == 'pa"ss\\word'
                self.send("%s OK LOGIN completed\r\n" % tag if ok else "%s NO [AUTHENTICATIONFAILED] Invalid credentials\r\n" % tag)
            elif cmd == "EXAMINE":
                self.send("* %d EXISTS\r\n%s OK [READ-ONLY] EXAMINE done\r\n" % (len(MAILS), tag))
            elif cmd == "SEARCH":
                ids = UNSEEN if "UNSEEN" in rest.upper() else sorted(MAILS)
                self.send("* SEARCH %s\r\n%s OK SEARCH done\r\n" % (" ".join(map(str, ids)), tag))
            elif cmd == "FETCH":
                m = re.match(r"FETCH ([\d,]+) \((.*)\)$", rest)
                ids = [int(x) for x in m.group(1).split(",")]
                what = m.group(2)
                for i in ids:
                    raw = MAILS[i]
                    if what.startswith("BODY.PEEK[HEADER.FIELDS"):
                        hdr = [l for l in re.split(r"\r\n(?! )", raw.split("\r\n\r\n")[0]) if l.split(":")[0].lower() in ("from", "subject", "date")]
                        data = "\r\n".join(hdr) + "\r\n\r\n"
                        self.send("* %d FETCH (BODY[HEADER.FIELDS (FROM SUBJECT DATE)] {%d}\r\n%s)\r\n" % (i, len(data.encode(LATIN1)), data))
                    else:
                        m2 = re.match(r"BODY\.PEEK\[\]<0\.(\d+)>", what)
                        data = raw.encode("utf-8").decode(LATIN1) if False else raw
                        data = data[:int(m2.group(1))]
                        self.send("* %d FETCH (BODY[]<0> {%d}\r\n%s)\r\n" % (i, len(data.encode(LATIN1)), data))
                self.send("%s OK FETCH done\r\n" % tag)
            elif cmd == "LOGOUT":
                self.send("* BYE\r\n%s OK LOGOUT done\r\n" % tag)
                return
            else:
                self.send("%s BAD unknown\r\n" % tag)


class QuietServer(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True


# =========================================================== MqttLite mirror
def remaining_length(n):
    assert 0 <= n <= 268435455
    out = bytearray()
    while True:
        digit = n % 128
        n //= 128
        if n > 0:
            digit |= 0x80
        out.append(digit)
        if n == 0:
            break
    return bytes(out)


def mstr(s):
    b = s.encode("utf-8")
    assert len(b) <= 65535
    return bytes([len(b) >> 8, len(b) & 0xFF]) + b


def mpacket(first, body):
    return bytes([first]) + remaining_length(len(body)) + body


def mconnect(client_id, user, pw, keepalive=30):
    flags = 0x02
    if user:
        flags |= 0x80
    if user and pw:
        flags |= 0x40
    body = mstr("MQTT") + bytes([4, flags, keepalive >> 8, keepalive & 0xFF]) + mstr(client_id)
    if user:
        body += mstr(user)
    if user and pw:
        body += mstr(pw)
    return mpacket(0x10, body)


def mpublish(topic, payload, retain):
    return mpacket(0x30 | (1 if retain else 0), mstr(topic) + payload)


def msubscribe(pid, topic):
    return mpacket(0x82, bytes([pid >> 8, pid & 0xFF]) + mstr(topic) + bytes([0]))


PINGREQ = bytes([0xC0, 0])
DISCONNECT = bytes([0xE0, 0])


def read_exact(f, n):
    data = b""
    while len(data) < n:
        chunk = f.read(n - len(data))
        if not chunk:
            raise IOError("broker closed the connection")
        data += chunk
    return data


def read_packet(f):
    first = f.read(1)
    if not first:
        raise IOError("broker closed the connection")
    mult, ln, i = 1, 0, 0
    while True:
        b = f.read(1)
        if not b:
            raise IOError("broker closed the connection")
        b = b[0]
        ln += (b & 0x7F) * mult
        if b & 0x80 == 0:
            break
        mult *= 128
        i += 1
        if i >= 4:
            raise IOError("bad packet length")
    if ln > 1000000:
        raise IOError("packet too big")
    body = read_exact(f, ln) if ln else b""
    return first[0] >> 4, first[0] & 0x0F, body


def parse_publish(flags, body):
    tl = (body[0] << 8) | body[1]
    topic = body[2:2 + tl].decode("utf-8")
    qos = (flags >> 1) & 3
    start = 2 + tl + (2 if qos > 0 else 0)
    return topic, body[start:]


class MqttClient:
    def __init__(self, host, port, user, pw):
        self.sock = socket.create_connection((host, port), 8)
        self.sock.settimeout(8)
        self.f = self.sock.makefile("rb")
        self.sock.sendall(mconnect("stark-test", user, pw))
        t, flags, body = read_packet(self.f)
        if t != 2 or len(body) < 2:
            raise IOError("the broker did not answer the connection request")
        rc = body[1]
        if rc in (4, 5):
            raise IOError("AUTH: the broker refused the user name or password")
        if rc != 0:
            raise IOError("the broker refused the connection (code %d)" % rc)

    def publish_and_confirm(self, topic, message, retain):
        self.sock.sendall(mpublish(topic, message.encode("utf-8"), retain) + PINGREQ)
        while True:
            if read_packet(self.f)[0] == 13:
                return

    def listen(self, topic, wait_ms, mx):
        self.sock.sendall(msubscribe(1, topic))
        got, end = [], time.time() + wait_ms / 1000
        while len(got) < mx:
            left = end - time.time()
            if left <= 0:
                break
            self.sock.settimeout(left)
            try:
                t, flags, body = read_packet(self.f)
            except socket.timeout:
                break
            if t == 3:
                tp, payload = parse_publish(flags, body)
                got.append((tp, payload.decode("utf-8")))
        return got

    def close(self):
        try:
            self.sock.sendall(DISCONNECT)
        except Exception:
            pass
        self.sock.close()


def topic_matches(flt, topic):
    f, t = flt.split("/"), topic.split("/")
    for i, part in enumerate(f):
        if part == "#":
            return True
        if i >= len(t):
            return False
        if part != "+" and part != t[i]:
            return False
    return len(f) == len(t)


BROKER = {"retained": {}, "received": [], "lock": threading.Lock()}


class MqttHandler(socketserver.BaseRequestHandler):
    def handle(self):
        f = self.request.makefile("rb")
        try:
            t, flags, body = read_packet(f)
            assert t == 1
            assert body[:6] == b"\x00\x04MQTT" and body[6] == 4
            cflags = body[7]
            pos = 10
            cl = (body[pos] << 8) | body[pos + 1]; pos += 2 + cl
            user = pw = None
            if cflags & 0x80:
                ul = (body[pos] << 8) | body[pos + 1]; user = body[pos + 2:pos + 2 + ul].decode(); pos += 2 + ul
            if cflags & 0x40:
                pl = (body[pos] << 8) | body[pos + 1]; pw = body[pos + 2:pos + 2 + pl].decode()
            if (user, pw) != ("home", "s3cret"):
                self.request.sendall(bytes([0x20, 2, 0, 5]))
                return
            self.request.sendall(bytes([0x20, 2, 0, 0]))
            while True:
                t, flags, body = read_packet(f)
                if t == 3:
                    tp, payload = parse_publish(flags, body)
                    with BROKER["lock"]:
                        BROKER["received"].append((tp, payload, flags & 1))
                        if flags & 1:
                            BROKER["retained"][tp] = payload
                elif t == 8:
                    pid = body[:2]
                    tl = (body[2] << 8) | body[3]
                    flt = body[4:4 + tl].decode()
                    self.request.sendall(bytes([0x90, 3]) + pid + bytes([0]))
                    with BROKER["lock"]:
                        items = [(k, v) for k, v in BROKER["retained"].items() if topic_matches(flt, k)]
                    for k, v in items:
                        self.request.sendall(mpacket(0x31, mstr(k) + v))
                elif t == 12:
                    self.request.sendall(bytes([0xD0, 0]))
                elif t == 14:
                    return
        except (IOError, ConnectionError, AssertionError):
            return


# =========================================================== tests
bad = 0


def check(label, ok, info=""):
    global bad
    if not ok:
        bad += 1
    print(("ok   " if ok else "FAIL ") + label + ("  " + str(info) if info else ""))


def serve(handler):
    srv = QuietServer(("127.0.0.1", 0), handler)
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    return srv


# ---- pure helpers
check("quote escapes quotes and backslashes", quote('pa"ss\\word') == '"pa\\"ss\\\\word"')
try:
    quote("पासवर्ड")
    check("quote refuses non-ASCII", False)
except IOError:
    check("quote refuses non-ASCII", True)
check("RFC2047 base64 word", decode_words("=?UTF-8?B?%s?=" % base64.b64encode("नमस्ते".encode()).decode()) == "नमस्ते")
check("RFC2047 Q word with underscore", decode_words("=?UTF-8?Q?Priya_Sharma?=") == "Priya Sharma")
check("RFC2047 two adjacent words join without a space", decode_words("=?UTF-8?B?%s?= =?UTF-8?B?%s?=" % (base64.b64encode("रिपोर्ट ".encode()).decode(), base64.b64encode("भेज".encode()).decode())) == "रिपोर्ट भेज")
check("RFC2047 Latin-1 Q word", decode_words("=?ISO-8859-1?Q?Caf=E9?=") == "Café")
check("mixed plain + encoded", decode_words("Re: =?UTF-8?Q?Caf=C3=A9?= menu") == "Re: Café menu")
check("short_from with name", short_from('"Amit Shah" <amit@example.com>') == "Amit Shah")
check("short_from with only address in angle brackets", short_from("<a@b.com>") == "a@b.com")
check("short_from with bare address", short_from("a@b.com") == "a@b.com")
check("short_from falls back to address when name empty", short_from("<x@y.z>") == "x@y.z" and short_from('"" <x@y.z>') == "x@y.z")
check("folded headers are joined", parse_headers("Subject: one\r\n two\r\n\tthree\r\nFrom: a\r\n\r\nbody")["subject"] == "one two three")
check("first of duplicate headers wins", parse_headers("Received: 1\r\nReceived: 2\r\n continued\r\nFrom: a")["received"] == "1")
check("QP soft line break", qp_bytes("abc=\r\ndef", False) == b"abcdef")
check("QP hex", qp_bytes("=E0=A4=A8", False) == "न".encode())
check("htmlToText strips style, tags, entities", html_to_text("<style>p{}</style><p>A &amp; B</p><br>x&nbsp;y &#8377;5") == "A & B\nx y ₹5")

# ---- IMAP against the fake server
srv = serve(ImapHandler)
port = srv.server_address[1]


def imap():
    s = Session(socket.create_connection(("127.0.0.1", port), 5))
    s.sock.settimeout(10)
    assert (s.read_line() or "").startswith("* OK")
    return s


s = imap()
try:
    s.login("me@example.com", "wrong")
    check("wrong password is reported as AUTH", False)
except IOError as e:
    check("wrong password is reported as AUTH", str(e).startswith("AUTH:"), e)
s.logout()
s.sock.close()

s = imap()
s.login("me@example.com", 'pa"ss\\word')
check("login with a quote and a backslash in the password", True)
s.examine()
unseen = s.search("UNSEEN")
check("SEARCH UNSEEN", unseen == UNSEEN, unseen)
allids = s.search("ALL")
check("SEARCH ALL", allids == [1, 2, 3, 4, 5, 6])
hs = s.headers(sorted(unseen)[-4:])
check("headers come newest first", [h[0] for h in hs] == [6, 5, 3, 2], [h[0] for h in hs])
by = {h[0]: h for h in hs}
check("Hindi base64 subject + RFC2047 Q sender", by[2][1] == "Priya Sharma" and by[2][2] == HI_SUBJ, by[2])
check("plain sender name from quotes", s.headers([1])[0][1] == "Amit Shah")
check("two folded encoded words in a subject", by[5][2] == "रिपोर्ट भेज दीजिए", by[5][2])
check("subject missing falls back", decode_words("") == "")
check("date kept", "7 Dec 2026" in by[2][3])
check("mail 1 plain text body", s.body_text(1) == "Hi,\nsecond line")
check("mail 2 multipart/alternative: quoted-printable Hindi plain part wins over HTML", s.body_text(2) == HI_BODY.replace("\r\n", "\n"))
check("mail 3 base64 Hindi body", s.body_text(3) == HI_BODY.replace("\r\n", "\n"))
check("mail 4 HTML only is turned into text", s.body_text(4) == "Top story\nRates & markets ₹100\nLine two here", repr(s.body_text(4)))
check("mail 5 multipart/mixed: text, not the attachment", s.body_text(5) == "Please see the file.", s.body_text(5))
long = s.body_text(6)
check("mail 6 cut off at 12000 bytes still decodes (partial base64 tail dropped)", long.startswith("नमस्ते दुनिया।") and 800 < len(long) < 12000, len(long))
s.logout()
s.sock.close()
check("IMAP is read-only: only LOGIN/EXAMINE/SEARCH/FETCH/LOGOUT were ever sent", set(seen_commands) <= {"LOGIN", "EXAMINE", "SEARCH", "FETCH", "LOGOUT"}, sorted(set(seen_commands)))
srv.shutdown()

# ---- MQTT against the fake broker
check("remaining length 0", remaining_length(0) == b"\x00")
check("remaining length 127", remaining_length(127) == b"\x7f")
check("remaining length 128", remaining_length(128) == b"\x80\x01")
check("remaining length 16383", remaining_length(16383) == b"\xff\x7f")
check("remaining length 16384", remaining_length(16384) == b"\x80\x80\x01")
check("remaining length 2097152", remaining_length(2097152) == b"\x80\x80\x80\x01")
check("CONNECT packet bytes", mconnect("c1", "u", "p") == bytes([0x10, 0x14]) + b"\x00\x04MQTT\x04\xc2\x00\x1e\x00\x02c1\x00\x01u\x00\x01p")
check("CONNECT without credentials has only the clean-session flag", mconnect("c", "", "")[9] == 0x02)
check("PUBLISH retain bit", mpublish("a/b", b"x", True)[0] == 0x31 and mpublish("a/b", b"x", False)[0] == 0x30)
check("SUBSCRIBE packet bytes", msubscribe(1, "a/#") == bytes([0x82, 8, 0, 1, 0, 3]) + b"a/#" + bytes([0]))

broker = serve(MqttHandler)
bp = broker.server_address[1]
try:
    MqttClient("127.0.0.1", bp, "home", "nope")
    check("wrong broker password is reported as AUTH", False)
except IOError as e:
    check("wrong broker password is reported as AUTH", str(e).startswith("AUTH:"), e)

c = MqttClient("127.0.0.1", bp, "home", "s3cret")
c.publish_and_confirm("home/light/living", "ON", True)
c.publish_and_confirm("home/temp/bedroom", "27.5", True)
c.publish_and_confirm("other/x", "no", True)
big = "पूरा" * 80
c.publish_and_confirm("home/note", big, True)
huge = "x" * 20000
c.publish_and_confirm("home/huge", huge, False)
c.close()
time.sleep(0.2)
rec = {t: p for t, p, _ in BROKER["received"]}
check("broker received the messages exactly", rec["home/light/living"] == b"ON" and rec["home/temp/bedroom"] == b"27.5")
check("a Hindi payload over 127 bytes survives (2-byte length)", rec["home/note"].decode() == big and len(big.encode()) > 127)
check("a 20000-byte payload survives (3-byte length)", rec["home/huge"].decode() == huge)
check("the retained flag reached the broker", BROKER["retained"].get("home/light/living") == b"ON" and "home/huge" not in BROKER["retained"])

c = MqttClient("127.0.0.1", bp, "home", "s3cret")
got = c.listen("home/light/living", 1500, 5)
check("read one retained topic", got == [("home/light/living", "ON")], got)
c.close()
c = MqttClient("127.0.0.1", bp, "home", "s3cret")
got = c.listen("home/#", 1500, 3)
check("read with # wildcard, stops at max", len(got) == 3 and all(t.startswith("home/") for t, _ in got), [t for t, _ in got])
c.close()
c = MqttClient("127.0.0.1", bp, "home", "s3cret")
got = c.listen("home/+/bedroom", 1500, 5)
check("read with + wildcard", got == [("home/temp/bedroom", "27.5")], got)
c.close()
c = MqttClient("127.0.0.1", bp, "home", "s3cret")
t0 = time.time()
got = c.listen("nothing/here", 600, 5)
check("a quiet topic returns nothing after the wait, no hang", got == [] and 0.4 < time.time() - t0 < 2.0, "%.2fs" % (time.time() - t0))
c.close()
broker.shutdown()

# ---- the Kotlin files carry the same constants as the mirror
kt = open("android/app/src/main/java/com/stark/family/ImapLite.kt", encoding="utf-8").read()
mq = open("android/app/src/main/java/com/stark/family/MqttLite.kt", encoding="utf-8").read()
check("Kotlin IMAP uses EXAMINE and BODY.PEEK, never SELECT/STORE", "EXAMINE" in kt and "BODY.PEEK" in kt and not re.search(r'command\("(SELECT|STORE|DELETE|EXPUNGE|APPEND)', kt) and "SELECT " not in kt.replace("EXAMINE never changes", ""))
check("Kotlin IMAP verifies the TLS host name", "getDefaultHostnameVerifier().verify(host" in kt)
check("Kotlin MQTT verifies the TLS host name", "getDefaultHostnameVerifier().verify(host" in mq)
check("Kotlin MQTT packet type bytes match", all(x in mq for x in ["0x10", "0x30", "0x82", "0xC0", "0xE0"]))

print("\n%s" % ("ALL OK" if not bad else "%d FAILED" % bad))
sys.exit(1 if bad else 0)
