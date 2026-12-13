package org.safeir.agent;

import java.util.*;
import org.springframework.stereotype.Component;

@Component
public final class ProposerRegistry {
    private final Map<String, Proposer> entries;

    @org.springframework.beans.factory.annotation.Autowired
    public ProposerRegistry(List<Proposer> implementations) {
        var index = new HashMap<String, Proposer>();
        for (var implementation : implementations) {
            String id = implementation.id();
            if (id == null || id.isBlank() || index.putIfAbsent(id, implementation) != null)
                throw new IllegalArgumentException("Missing or duplicate proposer ID: " + id);
        }
        entries = Map.copyOf(index);
    }

    // Legacy constructors take positional dependencies without registration metadata.
    public static ProposerRegistry legacy(RuleBasedAgent rules, OllamaAgent ollama) {
        return new ProposerRegistry(ollama == null ? Map.of("rules", rules)
            : Map.of("rules", rules, "ollama", ollama));
    }

    private ProposerRegistry(Map<String, Proposer> entries) {
        this.entries = entries;
    }

    public Proposer require(String id) {
        var implementation = id == null ? null : entries.get(id);
        if (implementation == null) throw new IllegalArgumentException("Unknown proposer ID");
        return implementation;
    }
}
