"""Keep the free Render web service awake: the relay pings its OWN public /health once a minute.

Why: Render spins a free web service down after 15 minutes without inbound traffic, and the next request then waits
about a minute for it to wake. A request to the service's public address from the service itself arrives through
Render's edge like any visitor's request, so it counts as inbound traffic. Once the relay is awake (every deploy and every
restart starts it) this thread keeps it awake, so the first message after a quiet night gets an instant answer.

Things to know:
 * Render grants 750 free instance hours per WORKSPACE per month, shared by all free web services. One service awake all
   month uses about 744 of them; a second free service awake all month does not fit, and Render then suspends ALL free
   services until the next month. KEEPALIVE_HOURS (below) limits the pings to the hours you are actually awake.
 * Render may restart a free service at any time. After a restart this thread starts again by itself.
 * Nothing here talks to any AI provider and no secret is sent: it is GET /health, which is an open page.

Settings (Render environment variables, all optional):
  KEEPALIVE_SECONDS      seconds between pings; default 60; 0 or "off" turns it off; kept between 30 and 840
  KEEPALIVE_HOURS        only ping in these local hours, e.g. "7-23" (07:00 up to but not including 23:00) or "22-6"
                         (across midnight); default: always
  KEEPALIVE_TZ_MINUTES   minutes east of UTC used for KEEPALIVE_HOURS; default 330 (India)
  KEEPALIVE_URL          address to ping; default RENDER_EXTERNAL_URL, which Render sets by itself
"""
import logging
import os
import threading
import time
import urllib.request

log = logging.getLogger("relay.keepalive")

DEFAULT_SECONDS = 60
MIN_SECONDS = 30      # no point hammering the relay
MAX_SECONDS = 840     # Render sleeps at 900 s of silence; leave a margin


def parse_window(text):
    """'7-23' -> (7, 23). Empty, invalid, or start == end (a whole day) -> None, meaning 'always'."""
    if not text or "-" not in str(text):
        return None
    a, _, b = str(text).strip().partition("-")
    try:
        start, end = int(a), int(b)
    except ValueError:
        return None
    if not (0 <= start <= 24 and 0 <= end <= 24) or start == end:
        return None
    return (start % 24, end % 24) if end != 24 else (start % 24, 0)


def clamp_interval(raw):
    """Seconds between pings, 0 = off. Unreadable values fall back to the default."""
    if raw is None or str(raw).strip() == "":
        return DEFAULT_SECONDS
    r = str(raw).strip().lower()
    if r in ("0", "off", "false", "no"):
        return 0
    try:
        n = int(float(r))
    except ValueError:
        return DEFAULT_SECONDS
    if n <= 0:
        return 0
    return max(MIN_SECONDS, min(MAX_SECONDS, n))


def _http_get(url, timeout=10):
    req = urllib.request.Request(url, headers={"User-Agent": "stark-keepalive/1", "X-Keepalive": "1"})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        resp.read(256)
        return resp.status == 200


class KeepAlive:
    def __init__(self, base_url, interval=DEFAULT_SECONDS, window=None, tz_minutes=330, fetch=None, clock=time.time):
        self.url = base_url.rstrip("/") + "/health"
        self.interval = interval
        self.window = window
        self.tz_minutes = tz_minutes
        self._fetch = fetch or _http_get
        self._clock = clock
        self._lock = threading.Lock()
        self._stop = threading.Event()
        self._thread = None
        self.sent = self.ok = self.fail = self.skipped = self.consecutive_fail = 0
        self.last_ok = None
        self.last_error = ""

    def in_window(self, now=None):
        if self.window is None:
            return True
        now = self._clock() if now is None else now
        hour = time.gmtime(now + self.tz_minutes * 60).tm_hour
        start, end = self.window
        return start <= hour < end if start < end else (hour >= start or hour < end)

    def tick(self):
        """One ping. True = answered 200, False = failed, None = skipped (outside the hours window)."""
        if not self.in_window():
            with self._lock:
                self.skipped += 1
            return None
        try:
            good = bool(self._fetch(self.url))
            err = "" if good else "not 200"
        except Exception as e:  # network trouble must never kill the thread
            good, err = False, type(e).__name__
        with self._lock:
            self.sent += 1
            if good:
                self.ok += 1
                self.consecutive_fail = 0
                self.last_ok = self._clock()
            else:
                self.fail += 1
                self.consecutive_fail += 1
                self.last_error = err
                n = self.consecutive_fail
        if not good and (n == 1 or n % 10 == 0):
            log.warning("keepalive ping failed (%s), %d in a row", err, n)
        return good

    def status(self):
        with self._lock:
            ago = None if self.last_ok is None else max(0, int(self._clock() - self.last_ok))
            return {"enabled": True, "interval_s": self.interval, "hours": "%d-%d" % self.window if self.window else "always",
                    "in_window_now": self.in_window(), "sent": self.sent, "ok": self.ok, "fail": self.fail,
                    "skipped_outside_hours": self.skipped, "consecutive_fail": self.consecutive_fail,
                    "last_ok_ago_s": -1 if ago is None else ago, "last_error": self.last_error}

    def start(self):
        """Start the background thread (once). Returns True if it was started now."""
        if self._thread is not None:
            return False
        self._thread = threading.Thread(target=self._run, name="keepalive", daemon=True)
        self._thread.start()
        return True

    def stop(self):
        self._stop.set()

    def _run(self):
        # first ping soon after boot, then every interval
        if self._stop.wait(min(20, self.interval)):
            return
        while True:
            self.tick()
            if self._stop.wait(self.interval):
                return


def from_env(env=None, **kw):
    """A KeepAlive from the environment, or None when it is off or there is no address to ping (local runs, tests)."""
    env = os.environ if env is None else env
    base = (env.get("KEEPALIVE_URL") or env.get("RENDER_EXTERNAL_URL") or "").strip()
    interval = clamp_interval(env.get("KEEPALIVE_SECONDS"))
    if not base or interval == 0 or not base.lower().startswith(("http://", "https://")):
        return None
    try:
        tz = int(env.get("KEEPALIVE_TZ_MINUTES", "330"))
    except ValueError:
        tz = 330
    return KeepAlive(base, interval, parse_window(env.get("KEEPALIVE_HOURS", "")), tz, **kw)
