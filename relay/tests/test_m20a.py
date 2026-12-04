import unittest
from app import create_app

class M20AOperationalTests(unittest.TestCase):
    def setUp(self):
        self.client = create_app(token="m20a-test-token").test_client()
        self.headers = {"X-App-Token": "m20a-test-token"}

    def test_request_id_and_security_headers(self):
        response = self.client.get("/health")
        self.assertTrue(response.headers.get("X-Request-ID"))
        self.assertEqual(response.headers.get("X-Content-Type-Options"), "nosniff")
        self.assertEqual(response.headers.get("Cache-Control"), "no-store")

    def test_metrics_are_authenticated_and_count_requests(self):
        self.client.get("/health")
        self.assertEqual(self.client.get("/ops/metrics").status_code, 401)
        response = self.client.get("/ops/metrics", headers=self.headers)
        self.assertEqual(response.status_code, 200)
        data = response.get_json()
        self.assertGreaterEqual(data["total_requests"], 2)
        self.assertIn("GET /health", data["routes"])
        self.assertNotIn("request bodies", data["privacy"])

    def test_diagnostics_never_returns_secret_values(self):
        response = self.client.get("/ops/diagnostics", headers=self.headers)
        self.assertEqual(response.status_code, 200)
        self.assertNotIn("m20a-test-token", response.get_data(as_text=True))

    def test_readiness(self):
        self.assertEqual(self.client.get("/ready").status_code, 200)
        self.assertEqual(create_app(token="").test_client().get("/ready").status_code, 503)

if __name__ == "__main__":
    unittest.main()
