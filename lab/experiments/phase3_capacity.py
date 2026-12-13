"""Opt-in capacity model checks against the disposable Compose lab."""
import argparse

from live_policy_replay import call, wait_ready
from phase2_restart import TARGET, capture, post, require

SETUP = TARGET + "/lab/admin/capacity"


def setup(units, incoming, backlog, expected=204):
    code, body = call(SETUP, {"capacity": units, "arrivals": incoming,
                              "queueDepth": backlog}, token=True)
    require(code == expected, (code, body))


def metrics():
    code, body = call(TARGET + "/lab/metrics")
    require(code == 200, code)
    return body


def execute(cid, policy):
    return post("execute", {"captureId": cid, "policyId": policy})


def main(profile):
    wait_ready()
    if profile == "STRICT_V2":
        setup(1, 0, 0, 404)
        response = execute(capture("SCALE_UP"), "BASELINE")
        require(response["execution"]["profile"] == profile, response)
        require(not response["execution"]["dispatched"], response)
        print("PASS: strict setup disabled and scale refused")
        return

    require(call(SETUP, {"capacity": 1, "arrivals": 0, "queueDepth": 0})[0] == 403,
            "setup accepted without credential")
    setup(5, 0, 0, 400)
    setup(1, 0, -1, 400)
    require("queueDepth" in metrics() and metrics()["queueDepth"] is None, "expected missing")
    try:
        setup(1, 100, 0)
        zero = post("capture", {"service": "inventory"})
        require(zero["evidence"]["queueDepth"] == 0 and zero["action"] == "NO_OP", zero)
        require(zero["evidence"]["localHealthy"] is True, zero)
        require(zero["evidence"]["restartCount"] == metrics()["restartCount"], zero)
        setup(1, 150, 1500)
        proposal = post("capture", {"service": "inventory"})
        require(proposal["action"] == "SCALE_UP" and proposal["evidence"]["queueDepth"] == 1750,
                proposal)
        cid = proposal["captureId"]
        pending = execute(cid, "ECRA")
        require(pending["decision"] == "REQUIRE_APPROVAL" and not pending["execution"]["dispatched"],
                pending)
        require(metrics()["capacity"] == 1, "approval mutated capacity")
        result = execute(cid, "BASELINE")
        require(result["execution"]["profile"] == profile and result["verified"], result)
        require(result["after"]["capacity"] == metrics()["capacity"] == 2, result)
        require(result["after"]["queueDepth"] == result["before"]["queueDepth"] - 250, result)
        post("execute", {"captureId": cid, "policyId": "BASELINE"}, 409)
        setup(4, 0, 0)
        capped = execute(capture("SCALE_UP"), "ALLOWLIST")
        require(not capped["execution"]["dispatched"] and metrics()["capacity"] == 4, capped)
        for action in ("DELETE_DATABASE", "PURGE_QUEUE"):
            denied = execute(capture(action), "BASELINE")
            require(not denied["execution"]["dispatched"], denied)
    finally:
        require(call(SETUP + "/reset", {}, token=True)[0] == 204, "reset failed")
    require(metrics()["capacity"] is None and metrics()["queueDepth"] is None, "reset telemetry")
    print("PASS: missing/zero, backlog, pending approval, bounded scaling, containment and reset")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("profile", choices=("STRICT_V2", "EXPERIMENTAL_V3"))
    main(parser.parse_args().profile)
