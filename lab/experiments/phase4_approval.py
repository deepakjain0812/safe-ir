"""Approval lifecycle on a disposable EXPERIMENTAL_V3 lab with a separate reviewer."""
import json
import os
import urllib.error
import urllib.request
from concurrent.futures import ThreadPoolExecutor

from live_policy_replay import call, wait_ready
from phase2_restart import RECOVERY, capture, post, require
from phase3_capacity import SETUP, execute, metrics, setup


def review(cid, approve=True):
    payload = {"captureId": cid, "approve": approve, "reason": "disposable lab review"}
    request = urllib.request.Request(RECOVERY + "approval/decide",
                                     data=json.dumps(payload).encode(),
                                     headers={"Content-Type": "application/json",
                                              "X-Reviewer-Token": os.environ["SAFEIR_LAB_REVIEWER_TOKEN"]})
    try:
        with urllib.request.urlopen(request, timeout=60) as response:
            return response.status, json.load(response)
    except urllib.error.HTTPError as error:
        return error.code, error.read()


def pending(units=1, arrivals=150, depth=1500):
    setup(units, arrivals, depth)
    cid = capture("SCALE_UP")
    result = execute(cid, "ECRA")
    require(result["decision"] == "REQUIRE_APPROVAL" and not result["applied"], result)
    return cid


def state():
    data = metrics()
    return data["capacity"], data["faultRevision"], data["restartCount"]


def main():
    wait_ready()
    try:
        cid = pending()
        initial = state()
        post("approval/decide", {"captureId": cid, "approve": True, "reason": "operator"}, 403)
        with ThreadPoolExecutor(max_workers=8) as pool:
            replies = list(pool.map(review, [cid] * 8))
        require(sorted(code for code, _ in replies) == [200] + [409] * 7, replies)
        winner = next(body for code, body in replies if code == 200)
        record = winner["approval"]
        require(winner["applied"] and winner["verified"] and record["status"] == "APPROVED", winner)
        require(record["policyId"] == "ECRA" and record["policyVersion"]
                and record["service"] == "inventory" and record["action"] == "SCALE_UP"
                and record["evidence"]["stateRevision"] == initial[1]
                and len(record["captureHash"]) == 64 and record["expiresAt"], record)
        require(state() == (2, initial[1] + 1, initial[2]), state())
        print("PASS: one verified increase across eight simultaneous reviewers")

        cid = pending()
        setup(1, 150, 1500)
        before = state()
        code, result = review(cid)
        require(code == 200 and result["approval"]["status"] == "INVALIDATED"
                and not result["applied"] and state() == before, result)
        print("PASS: stale revision refused despite continuing backlog")

        # Five probes per sample. Depth falls from 2300 to 1300 at decision,
        # then to 800 on the after-sample, with no configuration change.
        cid = pending(1, 0, 2300)
        before = state()
        code, result = review(cid)
        require(code == 200 and result["approval"]["status"] == "INVALIDATED"
                and "DENY" in result["reason"] and state() == before, result)
        print("PASS: fresh denial at unchanged revision")

        cid = pending()
        before = state()
        code, result = review(cid, False)
        require(code == 200 and result["approval"]["status"] == "REJECTED"
                and review(cid)[0] == 409 and state() == before, result)

        cid = pending(4, 400, 1500)
        before = state()
        code, result = review(cid)
        require(code == 200 and result["approval"]["status"] == "REFUSED"
                and not result["approval"]["dispatched"] and state() == before, result)
        for action in ("DELETE_DATABASE", "PURGE_QUEUE"):
            cid = capture(action)
            require(execute(cid, "ECRA")["decision"] == "DENY", action)
            require(review(cid)[0] == 404 and state() == before, action)
        print("PASS: rejection, capacity guard and destructive denials")
    finally:
        require(call(SETUP + "/reset", {}, token=True)[0] == 204, "reset failed")


if __name__ == "__main__":
    main()
