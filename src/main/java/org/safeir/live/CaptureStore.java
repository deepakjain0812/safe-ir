package org.safeir.live;

import java.time.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.safeir.model.Domain.Proposal;
import org.safeir.evidence.EvidenceSnapshot;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;

@org.springframework.stereotype.Component
@ConditionalOnProperty(name = "safeir.lab.enabled", havingValue = "true")
public final class CaptureStore {
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();

    public static String hash(Captured capture) {
        try {
            byte[] bytes = JSON.writeValueAsBytes(capture);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException | JsonProcessingException error) {
            throw new IllegalStateException("Cannot bind captured proposal", error);
        }
    }

    public record Captured(String id, String service, Proposal proposal, Instant created,
                           String proposerId, String proposerVersion, EvidenceSnapshot evidence) {}
    private record Entry(Captured capture, Set<String> arms) {}
    private final Map<String, Entry> entries = new ConcurrentHashMap<>();
    private final Duration ttl;

    public CaptureStore(@Value("${safeir.lab.capture-ttl:PT10M}") Duration ttl) {
        this.ttl = ttl;
    }

    public Captured save(String service, Proposal proposal, String proposerId,
                         String version, EvidenceSnapshot evidence) {
        Instant now = Instant.now();
        entries.values().removeIf(entry -> entry.capture().created().isBefore(now.minus(ttl)));
        var capture = new Captured(UUID.randomUUID().toString(), service, proposal,
            now, proposerId, version, evidence);
        entries.put(capture.id(), new Entry(capture, ConcurrentHashMap.newKeySet()));
        return capture;
    }

    public Captured get(String id) {
        Entry entry = entries.get(id);
        return entry == null ? null : entry.capture();
    }

    public Instant expiresAt(Captured capture) {
        return capture.created().plus(ttl);
    }

    public boolean expired(Captured capture) {
        return !Instant.now().isBefore(expiresAt(capture));
    }

    public boolean reserve(Captured capture, String arm) {
        Entry entry = entries.get(capture.id());
        return entry != null && entry.capture() == capture && !expired(capture) && entry.arms().add(arm);
    }
}
