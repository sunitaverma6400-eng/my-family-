"""Versioned app<->relay contract (M17). One place that says which relay this is and which apps it accepts.

The phone sends X-App-Version / X-App-Version-Code / X-Api-Version on every request (optional: old apps simply
do not). The relay never refuses an old app on this basis; it only REPORTS the mismatch so the phone can show it
in diagnostics instead of failing in some confusing way.
"""
API_VERSION = 1
RELAY_VERSION = "m21a"
MIN_APP_VERSION_CODE = 19  # app 1.7.0 (M16) is the oldest build this relay is tested against

FEATURES = [
    "chat", "chat_stream", "tools", "agent_step", "agent_look", "research", "family_ask", "family_room",
    "stt", "tts", "embed", "vision_describe", "summarize", "rule_from_text",
    "tool_policy", "audit", "orchestrate", "version_contract", "rule_triggers_v2", "run_idempotency",
    "distributed_mesh_registry", "mesh_heartbeat", "evolution_log_analysis",
    "request_correlation_ids", "privacy_preserving_telemetry", "ops_diagnostics", "readiness_probe",
    "multi_agent_collaboration_plan", "persistent_task_scheduler", "declarative_skill_catalog", "revisioned_device_sync",
]


def app_info(headers):
    """(name, code, api) from request headers; code/api are ints or None when missing or malformed."""
    def _int(v):
        try:
            return int(str(v).strip())
        except (TypeError, ValueError):
            return None
    name = str(headers.get("X-App-Version", "") or "")[:20]
    return name, _int(headers.get("X-App-Version-Code")), _int(headers.get("X-Api-Version"))


def compat(code, api):
    """Verdict for the diagnostics screen. status: ok | app_too_old | app_newer | unknown."""
    if code is None and api is None:
        return {"status": "unknown", "detail": "app ने अपना version नहीं बताया (पुराना build?)"}
    if api is not None and api > API_VERSION:
        return {"status": "app_newer", "detail": f"app API v{api} चाहता है, relay v{API_VERSION} है — Render पर नया relay चढ़ाइए"}
    if code is not None and code < MIN_APP_VERSION_CODE:
        return {"status": "app_too_old", "detail": f"app build {code} पुराना है (कम से कम {MIN_APP_VERSION_CODE}) — नया APK लगाइए"}
    return {"status": "ok", "detail": ""}


def describe():
    return {"relay_version": RELAY_VERSION, "api_version": API_VERSION,
            "min_app_version_code": MIN_APP_VERSION_CODE, "features": FEATURES}
