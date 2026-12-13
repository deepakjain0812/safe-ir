package org.safeir.policy;

import java.util.*;
import org.springframework.stereotype.Component;

@Component
public final class PolicyRegistry {
    private final Map<String, AuthorizationPolicy> entries;

    public PolicyRegistry(List<AuthorizationPolicy> implementations) {
        var index = new HashMap<String, AuthorizationPolicy>();
        for (var implementation : implementations) {
            String id = implementation.id();
            if (id == null || id.isBlank() || index.putIfAbsent(id, implementation) != null)
                throw new IllegalArgumentException("Missing or duplicate policy ID: " + id);
        }
        entries = Map.copyOf(index);
    }

    public AuthorizationPolicy require(String id) {
        var implementation = id == null ? null : entries.get(id);
        if (implementation == null) throw new IllegalArgumentException("Unknown policy ID");
        return implementation;
    }
}
