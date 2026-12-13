package org.safeir.lab;

public record LabMetrics(String service, long requestCount, long failureCount, String faultMode,
                         long faultRevision, long restartCount, boolean localHealthy,
                         Integer capacity, Integer queueDepth) {}
