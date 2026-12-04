import unittest
from observability import Telemetry

class Clock:
    def __init__(self): self.t = 10.0
    def __call__(self): return self.t

class TelemetryTests(unittest.TestCase):
    def test_counts_and_latency_are_aggregated(self):
        c = Clock(); t = Telemetry(clock=c)
        t.record('GET', '/health', 200, 12)
        t.record('GET', '/health', 503, 30)
        snap = t.snapshot()
        self.assertEqual(snap['total_requests'], 2)
        self.assertEqual(snap['routes']['GET /health']['avg_ms'], 21)
        self.assertEqual(snap['last_server_error']['status'], 503)

    def test_sample_storage_is_bounded(self):
        t = Telemetry(sample_limit=50)
        for i in range(100): t.record('GET', '/health', 200, i)
        self.assertEqual(t.snapshot()['routes']['GET /health']['sampled'], 50)

if __name__ == '__main__': unittest.main()
