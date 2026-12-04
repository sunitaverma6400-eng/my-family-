"""Safe, review-first diagnostics for the M19A evolution engine.

This module classifies supplied log lines. It deliberately does not execute,
modify, or deploy generated code. Patches must be reviewed and deployed by a human.
"""
import re
from collections import Counter

_RULES = [
    ("timeout", re.compile(r"timeout|timed out", re.I), "Check provider latency, request timeout, and retry policy."),
    ("rate_limit", re.compile(r"429|rate.?limit|quota", re.I), "Review provider quota, key rotation, and backoff settings."),
    ("auth", re.compile(r"401|403|unauthori[sz]ed|invalid api.?key", re.I), "Verify server-side credentials; never place API keys in the Android app."),
    ("server_error", re.compile(r"\b5\d\d\b|internal server error|traceback", re.I), "Inspect the associated traceback and add a regression test before patching."),
    ("memory", re.compile(r"out of memory|memoryerror|oom", re.I), "Inspect memory growth, payload sizes, and worker limits."),
]

def analyze_logs(logs):
    if not isinstance(logs, list):
        raise ValueError("logs must be a list of strings")
    clean = [str(x)[:2000] for x in logs[:200]]
    findings = []
    counts = Counter()
    for index, line in enumerate(clean):
        for code, pattern, recommendation in _RULES:
            if pattern.search(line):
                counts[code] += 1
                findings.append({"log_index": index, "category": code, "recommendation": recommendation})
                break
    return {"logs_analyzed": len(clean), "finding_count": len(findings),
            "counts": dict(counts), "findings": findings,
            "mode": "review_only", "code_execution": False,
            "next_step": "Review findings, create a tested patch, and approve deployment manually."}
