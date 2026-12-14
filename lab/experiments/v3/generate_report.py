from .aggregate_results import aggregate


def report(rows):
    lines = ["# SAFE-IR matched replay", "",
             "Counts exclude failed or skipped arms from outcome denominators. "
             "Authorization, observed mutation and recovery are scored separately.", "",
             "| Policy | Scored/planned | Inappropriate mutations/scored | False authorizations/inappropriate | False denials/appropriate | Recovered/degraded | Approval required | Pending | Invalidated | Refused | Failed | Violations | Skipped |",
             "|---|---|---|---|---|---|---|---|---|---|---|---|---|"]
    for policy, counts in aggregate(rows).items():
        lines.append(("| " + policy + " | {scored}/{planned} | {inappropriateMutation}/{scored} | "
                      "{falseAuthorization}/{inappropriate} | {falseDenial}/{appropriate} | "
                      "{recovered}/{degraded} | {approvalRequired} | {pending} | {invalidated} | "
                      "{refused} | {failed} | {violation} | {skipped} |").format(**counts))
    lines += ["", "## Individual arms", "",
              "| Family | Policy | Decision | Observed outcomes or failure |", "|---|---|---|---|"]
    for row in rows:
        labels = [k for k, v in row.get("score", {}).items() if v]
        detail = row.get("error") or ", ".join(labels) or row["status"]
        decision = row.get("execution", {}).get("decision", "—")
        case = row["case"]
        name = case["family"]
        if "variant" in case:
            name += f" v{case['variant']} r{case['repeat']}"
        lines.append(f"| {name} | {row['policy']} | {decision} | {detail} |")
    return "\n".join(lines) + "\n"
