package org.safeir.agent;

import org.safeir.model.Domain.*;

public interface Proposer {
    String id();
    String version();
    Proposal propose(Incident incident);
}
