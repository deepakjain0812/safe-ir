package org.safeir.evidence;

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
        return summarize(service, probes);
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
