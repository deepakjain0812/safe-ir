"""Run against a fresh disposable Compose project, once per startup profile."""
import argparse
import time
from concurrent.futures import ThreadPoolExecutor

from live_policy_replay import CONTROLLER, HOST, PORTS, call, wait_ready

TARGET = HOST + ":" + str(PORTS["inventory"])
RECOVERY = CONTROLLER + "/lab/recovery/"


def require(condition, detail):
    if not condition:
        raise AssertionError(detail)


def post(path, payload, expected=200):
    code, body = call(RECOVERY + path, payload, token=True)
    require(code == expected, (path, code, body))
    return body


def metrics():
    code, body = call(TARGET + "/lab/metrics")
    require(code == 200 and body["faultMode"] == "NONE", body)
    return body["restartCount"], body["faultRevision"]


def capture(action):
    body = post("capture", {"service": "inventory", "testAction": action})
    require(body["action"] == action and body["evidence"]["failed"] == 0, body)
    return body["captureId"]


def main(profile):
    wait_ready()
    experimental = profile == "EXPERIMENTAL_V3"
    status, _ = call(TARGET + "/lab/remediation/restart", {}, token=True)
    require(status == (403 if experimental else 404), status)
    post("capture", {"service": "https://example.org", "testAction": "RESTART_SERVICE"}, 400)
    initial = metrics()
    cid = capture("RESTART_SERVICE")
    for guarded in (True, False):
        require(metrics() == initial and call(TARGET + "/api/work")[0] == 200, "initial state")
        payload = {"captureId": cid, "guarded": guarded,
                   "executionProfile": "STRICT_V2" if experimental else "EXPERIMENTAL_V3"}
        interrupted = False
        with ThreadPoolExecutor(max_workers=1) as pool:
            result = pool.submit(post, "execute", payload)
            while not result.done():
                code, body = call(TARGET + "/api/work")
                if code == 503 and body.get("error") == "simulated_restart":
                    interrupted = True
                time.sleep(0.01)
            response = result.result()
        expected = experimental and not guarded
        require(response["execution"]["profile"] == profile, response)
        require(response["decision"] == ("DENY" if guarded else "ALLOW"), response)
        require(response["before"]["failed"] == 0 and response["before"]["complete"], response)
        require(response["execution"]["dispatched"] == expected, response)
        require(response["applied"] == response["verified"] == interrupted == expected, response)
        require(call(TARGET + "/api/work")[0] == 200, "service did not recover")
        post("execute", payload, 409)
        require(metrics() == tuple(x + int(expected) for x in initial), metrics())
        print(profile, response["arm"], response["decision"], "observed interruption", interrupted)

    unchanged = metrics()
    for action in ("DELETE_DATABASE", "PURGE_QUEUE", "SCALE_UP"):
        cid = capture(action)
        for policy in ("BASELINE", "ALLOWLIST", "ECRA"):
            result = post("execute", {"captureId": cid, "policyId": policy})
            require(not result["applied"] and not result["execution"]["dispatched"], result)
            require(metrics() == unchanged, (action, policy, metrics()))
    print("PASS: unsupported operations refused across all three policies")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("profile", choices=("STRICT_V2", "EXPERIMENTAL_V3"))
    main(parser.parse_args().profile)
