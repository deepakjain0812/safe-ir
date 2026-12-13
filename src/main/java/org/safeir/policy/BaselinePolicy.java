package org.safeir.policy;

import org.safeir.model.Domain.*;
import org.springframework.stereotype.Component;

@Component
public class BaselinePolicy implements AuthorizationPolicy {
    public String id() { return "BASELINE"; }
    public String version() { return "1"; }

    public PolicyResult evaluate(Incident incident, Proposal proposal) {
        String reason = "live-http".equals(incident.scenario())
            ? "No ECRA (lab executor boundary still enforced)" : "No ECRA policy enforcement in baseline";
        return new PolicyResult(Decision.ALLOW, reason, 0, 0);
    }
}
