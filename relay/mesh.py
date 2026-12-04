"""M19A worker mesh registry.

Redis is used when REDIS_URL is configured and redis-py is installed. Otherwise a
single-process in-memory registry is used (suitable for local development only).
No peer can execute code or issue commands through this registry.
"""
from __future__ import annotations
import json, os, re, threading, time

_NODE_RE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._:-]{2,63}$")

class MeshRegistry:
    def __init__(self, redis_url=None, clock=None):
        self.clock = clock or time.time
        self._lock = threading.RLock()
        self._nodes = {}
        self._redis = None
        url = redis_url or os.environ.get("REDIS_URL", "")
        if url:
            try:
                import redis
                client = redis.Redis.from_url(url, decode_responses=True, socket_connect_timeout=2,
                                             socket_timeout=2, health_check_interval=30)
                client.ping()
                self._redis = client
            except Exception:
                # Fail closed to local mode; status explicitly reports the backend.
                self._redis = None

    @property
    def backend(self):
        return "redis" if self._redis is not None else "local"

    def _key(self, node_id):
        return "stark:m19a:mesh:nodes:" + node_id

    def heartbeat(self, node_id, role="worker", capabilities=None, metadata=None):
        node_id = str(node_id or "").strip()
        if not _NODE_RE.fullmatch(node_id):
            raise ValueError("node_id must be 3-64 safe characters")
        role = str(role or "worker")[:32]
        caps = [str(x)[:48] for x in (capabilities or [])[:30] if isinstance(x, (str, int))]
        safe_meta = {}
        if isinstance(metadata, dict):
            for k, v in list(metadata.items())[:20]:
                if isinstance(v, (str, int, float, bool)):
                    safe_meta[str(k)[:40]] = str(v)[:120]
        now = int(self.clock())
        row = {"node_id": node_id, "role": role, "capabilities": caps,
               "metadata": safe_meta, "last_seen": now, "status": "online"}
        if self._redis is not None:
            self._redis.set(self._key(node_id), json.dumps(row), ex=180)
        else:
            with self._lock:
                self._nodes[node_id] = row
        return row

    def leave(self, node_id):
        if self._redis is not None:
            return bool(self._redis.delete(self._key(str(node_id))))
        with self._lock:
            return self._nodes.pop(str(node_id), None) is not None

    def status(self, stale_after=90):
        now = int(self.clock())
        if self._redis is not None:
            rows = []
            for key in self._redis.scan_iter(match="stark:m19a:mesh:nodes:*", count=100):
                raw = self._redis.get(key)
                if raw:
                    try: rows.append(json.loads(raw))
                    except (ValueError, TypeError): pass
        else:
            with self._lock:
                rows = list(self._nodes.values())
        for row in rows:
            row["status"] = "online" if now - int(row.get("last_seen", 0)) <= stale_after else "stale"
        rows.sort(key=lambda x: x.get("node_id", ""))
        return {"backend": self.backend, "node_count": len(rows),
                "online": sum(r["status"] == "online" for r in rows),
                "stale_after_s": stale_after, "nodes": rows,
                "note": "Local registry is process-local; configure REDIS_URL for shared multi-instance state." if self.backend == "local" else "Redis-backed shared registry."}
