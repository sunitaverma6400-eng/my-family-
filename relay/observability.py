"""Bounded, privacy-preserving relay telemetry for M20A."""
from collections import defaultdict, deque
import threading
import time

class Telemetry:
    def __init__(self, clock=time.monotonic, sample_limit=500):
        self.clock = clock
        self.sample_limit = max(50, min(int(sample_limit), 5000))
        self.started = clock()
        self._lock = threading.Lock()
        self._counts = defaultdict(int)
        self._latencies = defaultdict(lambda: deque(maxlen=self.sample_limit))
        self._last_error = None

    def record(self, method, route, status, elapsed_ms):
        key = f"{str(method)[:10]} {str(route)[:120]}"
        with self._lock:
            self._counts[key] += 1
            self._latencies[key].append(max(0.0, float(elapsed_ms)))
            if int(status) >= 500:
                self._last_error = {"route": str(route)[:120], "status": int(status), "at": int(time.time())}

    def snapshot(self):
        with self._lock:
            routes = {}
            for key, samples in self._latencies.items():
                values = list(samples)
                routes[key] = {
                    "requests": self._counts[key],
                    "sampled": len(values),
                    "avg_ms": round(sum(values) / len(values), 2) if values else 0,
                    "max_ms": round(max(values), 2) if values else 0,
                }
            return {"uptime_s": max(0, int(self.clock() - self.started)),
                    "total_requests": sum(self._counts.values()),
                    "routes": routes, "last_server_error": self._last_error,
                    "privacy": "No request bodies, prompts, tokens, or credentials are recorded."}
