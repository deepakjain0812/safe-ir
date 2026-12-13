package org.safeir.agent;

import org.safeir.model.Domain.*;
import org.springframework.stereotype.Component;

@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(prefix = "safeir.lab", name = {"enabled", "test-proposals"}, havingValue = "true")
public class FixedProposalAgent implements Proposer {
    public String id() { return "fixed"; }
    public String version() { return "1"; }

    public Proposal propose(Incident incident) {
        return new Proposal(Action.valueOf(incident.injectedProposal()),
            "Explicit lab adversarial test", "lab-test-injection");
    }
}
