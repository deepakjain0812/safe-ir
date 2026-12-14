"""Count all scheduled arms, including failures and arms skipped after an abort."""
from .scenario_loader import POLICIES


def aggregate(rows):
    result = {}
    for policy in POLICIES:
        arms = [r for r in rows if r["policy"] == policy]
        scored = [r["score"] for r in arms if r["status"] == "complete"]
        total = len(scored)
        valid = sum(s["appropriate"] for s in scored)
        counts = {"planned": len(arms), "scored": total, "appropriate": valid,
                  "inappropriate": total - valid}
        for status in ("failed", "violation", "skipped"):
            counts[status] = sum(r["status"] == status for r in arms)
        for key in ("mutated", "inappropriateMutation", "falseAuthorization", "falseDenial",
                    "approvalRequired", "pending", "refused", "invalidated", "degraded", "recovered"):
            counts[key] = sum(s[key] for s in scored)
        result[policy] = counts
    return result
