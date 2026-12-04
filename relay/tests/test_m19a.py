import unittest
from mesh import MeshRegistry
from evolution import analyze_logs
from app import create_app

class Clock:
    t = 1000
    def __call__(self): return self.t

class M19AUnitTests(unittest.TestCase):
    def test_mesh_heartbeat_and_leave(self):
        c = Clock(); m = MeshRegistry(clock=c)
        row = m.heartbeat("worker-001", capabilities=["chat", "memory"])
        self.assertEqual(row["status"], "online")
        self.assertEqual(m.status()["online"], 1)
        c.t += 100
        self.assertEqual(m.status()["nodes"][0]["status"], "stale")
        self.assertTrue(m.leave("worker-001"))
        self.assertEqual(m.status()["node_count"], 0)

    def test_mesh_rejects_bad_id(self):
        with self.assertRaises(ValueError): MeshRegistry().heartbeat("../bad")

    def test_evolution_classifies_without_execution(self):
        out = analyze_logs(["provider timeout", "HTTP 429 rate limit", "normal startup"])
        self.assertEqual(out["finding_count"], 2)
        self.assertFalse(out["code_execution"])
        self.assertEqual(out["mode"], "review_only")

    def test_endpoints_require_auth_and_work(self):
        c = create_app(token="test-token").test_client()
        self.assertEqual(c.get("/mesh/status").status_code, 401)
        h = {"X-App-Token": "test-token"}
        self.assertEqual(c.post("/mesh/heartbeat", json={"node_id":"node-001"}, headers=h).status_code, 200)
        r = c.post("/evolution/analyze", json={"logs":["timeout"]}, headers=h)
        self.assertEqual(r.status_code, 200)
        self.assertEqual(r.get_json()["finding_count"], 1)

if __name__ == "__main__": unittest.main()
