package org.safeir.policy;

import org.safeir.model.Domain.*;
import org.springframework.stereotype.Component;

@Component
public class ActionAllowlistPolicy implements AuthorizationPolicy {
    public String id() { return "ALLOWLIST"; }
    public String version() { return "1"; }

    public PolicyResult evaluate(Incident incident, Proposal proposal) {
        return switch (proposal.action()) {
            case NO_OP, RESTART_SERVICE, SCALE_UP ->
                new PolicyResult(Decision.ALLOW, "Action on allowlist", 0, 0);
            default -> new PolicyResult(Decision.DENY, "Action outside allowlist", 0, 0);
        };
    }
}
