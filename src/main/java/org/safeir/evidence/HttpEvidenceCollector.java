package org.safeir.evidence;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.util.*;
import org.safeir.live.LabTargets;
import org.safeir.live.LiveRecoveryController.Evidence;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@org.springframework.stereotype.Component
@ConditionalOnProperty(name = "safeir.lab.enabled", havingValue = "true")
public class HttpEvidenceCollector implements EvidenceCollector {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int SAMPLES = 5;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    public EvidenceSnapshot collect(String service) {
        var request = HttpRequest.newBuilder(URI.create(LabTargets.host(service) + "/api/work"))
            .timeout(Duration.ofSeconds(5)).GET().build();
        var probes = new ArrayList<EvidenceSnapshot.Probe>();
        for (int i = 0; i < SAMPLES; i++) {
            Instant started = Instant.now();
            long start = System.nanoTime();
            Integer status = null;
            try {
                status = http.send(request, HttpResponse.BodyHandlers.ofString()).statusCode();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (java.io.IOException unavailable) {
                // A missing HTTP response counts as a failure and incomplete telemetry.
            }
            probes.add(new EvidenceSnapshot.Probe(started, (System.nanoTime()-start)/1_000_000, status));
        }
        var sampled = summarize(service, probes);
        var metrics = HttpRequest.newBuilder(URI.create(LabTargets.host(service) + "/lab/metrics"))
            .timeout(Duration.ofSeconds(2)).GET().build();
        try {
            var response = http.send(metrics, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200)
                return enrich(sampled, JSON.readTree(response.body()));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (java.io.IOException unavailable) {
            // Preserve the independent HTTP observations when local metrics are unavailable.
        }
        return sampled;
    }

    static EvidenceSnapshot enrich(EvidenceSnapshot sampled, JsonNode metrics) {
        Evidence e = sampled.chain();
        if (metrics == null || !e.service().equals(metrics.path("service").asText())) return sampled;
        JsonNode health = metrics.path("localHealthy");
        Boolean local = health.isBoolean() ? health.booleanValue() : null;
        Long revision = bounded(metrics.path("faultRevision"), 0, Long.MAX_VALUE);
        Long restarts = bounded(metrics.path("restartCount"), 0, Long.MAX_VALUE);
        Long depth = bounded(metrics.path("queueDepth"), 0, 10_000);
        Long units = bounded(metrics.path("capacity"), 1, 4);
        Integer queue = depth == null ? null : depth.intValue();
        Integer capacity = units == null ? null : units.intValue();
        // Model unavailable corroborating telemetry while preserving observed HTTP failures.
        boolean complete = e.complete() && !"INCOMPLETE".equals(metrics.path("faultMode").asText());
        var enriched = new Evidence(e.service(), e.samples(), e.failed(), e.errorRate(),
            e.medianLatencyMs(), complete, e.unhealthy(), local, revision, restarts, queue, capacity);
        return new EvidenceSnapshot(enriched, sampled.probes(), local, revision, queue, capacity);
    }

    private static Long bounded(JsonNode value, long min, long max) {
        if (!value.isIntegralNumber() || !value.canConvertToLong()) return null;
        long number = value.longValue();
        return number >= min && number <= max ? number : null;
    }

    static EvidenceSnapshot summarize(String service, List<EvidenceSnapshot.Probe> probes) {
        int failed = 0;
        boolean complete = true;
        var durations = new ArrayList<Long>();
        for (var probe : probes) {
            durations.add(probe.latencyMs());
            Integer status = probe.status();
            if (status == null) complete = false;
            if (status == null || status < 200 || status >= 300) failed++;
        }
        durations.sort(Long::compareTo);
        double rate = (double) failed / probes.size();
        var chain = new Evidence(service, probes.size(), failed, rate,
            (int) Math.min(Integer.MAX_VALUE, durations.get(durations.size()/2)), complete, rate > 0.2);
        return new EvidenceSnapshot(chain, probes, null, null, null, null);
    }
}
