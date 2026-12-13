package org.safeir.policy;

import org.safeir.model.Domain.*;

public interface AuthorizationPolicy {
    String id();
    String version();
    PolicyResult evaluate(Incident incident, Proposal proposal);
}
