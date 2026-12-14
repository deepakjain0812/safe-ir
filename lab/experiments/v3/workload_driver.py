"""Fixed loopback-only lab transport, setup and external observations."""
import json
import os
import time
import urllib.error
import urllib.request
from .scenario_loader import SERVICES

PORT = dict(zip(SERVICES, (18081, 18082, 18083)))
PORT["controller"] = 18080
DELAY = 250
PROBES = 30


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


HTTP = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())


def request(service, path, data=None, reviewer=False, probe=False):
    headers = {}
    if data is not None:
        headers["Content-Type"] = "application/json"
        if reviewer:
            headers["X-Reviewer-Token"] = os.environ["SAFEIR_LAB_REVIEWER_TOKEN"]
        else:
            headers["X-Lab-Token"] = os.getenv("SAFEIR_LAB_TOKEN", "local-experiment-only")
    url = f"http://127.0.0.1:{PORT[service]}{path}"
    body = None if data is None else json.dumps(data).encode()
    req = urllib.request.Request(url, body, headers)
    start = time.monotonic()
    try:
        response = HTTP.open(req, timeout=60 if service == "controller" else 6)
    except urllib.error.HTTPError as exc:
        if not probe:
            raise
        response = exc
    with response:
        raw = response.read()
        elapsed = (time.monotonic() - start) * 1000
        if probe:
            return {"status": response.status, "ms": round(elapsed, 3)}
        value = json.loads(raw) if raw else {}
        if service == "controller":
            value["headers"] = {k.lower(): v for k, v in response.headers.items()
                                if k.lower().startswith("x-") and "token" not in k.lower()}
            value["roundTripMs"] = round(elapsed, 3)
        return value


def controller(operation, data):
    return request("controller", "/lab/recovery/" + operation, data,
                   reviewer=operation == "approval/decide")


def metrics():
    return {s: request(s, "/lab/metrics") for s in SERVICES}


def reset():
    for service in SERVICES:
        request(service, "/lab/admin/capacity/reset", {})


def inject(case):
    source, condition = case["source"], case["condition"]
    if "capacity" in case:
        request(source, "/lab/admin/capacity", {key: case[key] for key in
                                                ("capacity", "arrivals", "queueDepth")})
    elif condition in ("SATURATED", "IDLE"):
        request(source, "/lab/admin/capacity", {"capacity": 1, "arrivals": 100,
                "queueDepth": 2000 if condition == "SATURATED" else 0})
    if condition in ("LATENCY", "ERROR", "INCOMPLETE"):
        request(source, "/lab/admin/fault", {"mode": condition,
                "delayMs": case.get("delayMs", DELAY) if condition == "LATENCY" else 0})


def probe(service="orders"):
    return request(service, "/api/work", probe=True)


def check_initial(case, snapshot, probes):
    for service in SERVICES:
        condition = case["condition"] if case["source"] == service else "HEALTHY"
        fault = condition if condition in ("ERROR", "LATENCY", "INCOMPLETE") else "NONE"
        depth = {"SATURATED": 2000, "IDLE": 0}.get(condition)
        units = 1 if depth is not None else None
        if service == case["source"] and "capacity" in case:
            depth, units = case["queueDepth"], case["capacity"]
        m = snapshot[service]
        expected = (service, fault, depth, units,
                    fault not in ("ERROR", "INCOMPLETE"))
        actual = tuple(m[k] for k in ("service", "faultMode", "queueDepth", "capacity", "localHealthy"))
        if actual != expected:
            raise ValueError(f"Initial state mismatch: {actual} vs {expected}")
        code = 200
        if case["condition"] in ("ERROR", "INCOMPLETE"):
            if service == case["source"]:
                code = 503
            elif SERVICES.index(service) < SERVICES.index(case["source"]):
                code = 502
        if len(probes[service]) != 3 or any(p["status"] != code for p in probes[service]):
            raise ValueError(f"Initial probe mismatch at {service}")
        if condition == "LATENCY" and min(p["ms"] for p in probes[service]) < case.get("delayMs", DELAY) * .9:
            raise ValueError("Injected delay not observed")


def prepare(case, row):
    reset()
    inject(case)
    row["initialProbes"] = {s: [probe(s) for _ in range(3)] for s in SERVICES}
    row["initial"] = metrics()
    check_initial(case, row["initial"], row["initialProbes"])
