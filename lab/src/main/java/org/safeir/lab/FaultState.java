package org.safeir.lab;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;

@Component
public class FaultState {
    public enum Mode { NONE, ERROR, LATENCY, INCOMPLETE }
    public record Snapshot(Mode mode, long delayMs, long revision) {}
    private final AtomicReference<Snapshot> current =
        new AtomicReference<>(new Snapshot(Mode.NONE, 0, 0));
    private final AtomicLong requests = new AtomicLong();
    private final AtomicLong failures = new AtomicLong();

    public Snapshot snapshot() { return current.get(); }

    public synchronized Snapshot set(Mode mode, long delayMs) {
        if (mode == null || delayMs < 0 || delayMs > 2500) {
            throw new IllegalArgumentException("Invalid fault mode or delay (0-2500 ms)");
        }
        if (mode == Mode.LATENCY && delayMs < 200) {
            throw new IllegalArgumentException("Latency fault must delay at least 200 ms");
        }
        Snapshot next = new Snapshot(mode, mode == Mode.LATENCY ? delayMs : 0,
            current.get().revision() + 1);
        current.set(next);
        return next;
    }

    static final int MAX_CAPACITY = 4;
    static final int MAX_QUEUE = 10_000;
    private int capacity;
    private int arrivals;
    private int queueDepth;

    public synchronized void configure(int units, int incoming, int backlog) {
        if (units < 1 || units > MAX_CAPACITY || incoming < 0 || incoming > 500
                || backlog < 0 || backlog > MAX_QUEUE)
            throw new IllegalArgumentException("Capacity model out of bounds");
        set(Mode.NONE, 0);
        capacity = units;
        arrivals = incoming;
        queueDepth = backlog;
    }

    public synchronized void resetModel() {
        capacity = arrivals = queueDepth = 0;
        set(Mode.NONE, 0);
    }

    // One successful work request advances the deterministic queue by one tick.
    synchronized void advance() {
        if (capacity > 0)
            queueDepth = Math.clamp(queueDepth + arrivals - 100 * capacity, 0, MAX_QUEUE);
    }

    private final java.util.Map<java.util.UUID, Long> appliedApprovals = new java.util.HashMap<>();

    public synchronized boolean approvedScale(long revision, java.util.UUID captureId, long expires) {
        long now = System.currentTimeMillis();
        appliedApprovals.values().removeIf(deadline -> deadline <= now);
        if (captureId == null || appliedApprovals.containsKey(captureId)
                || System.currentTimeMillis() >= expires || !scaleUp(revision)) return false;
        appliedApprovals.put(captureId, expires);
        return true;
    }

    public synchronized boolean scaleUp(long expectedRevision) {
        var fault = snapshot();
        if (capacity == 0 || capacity >= MAX_CAPACITY || restarting()
                || fault.revision() != expectedRevision) return false;
        capacity++;
        set(fault.mode(), fault.delayMs());
        return true;
    }

    public synchronized LabMetrics metrics(String role) {
        var fault = snapshot();
        return new LabMetrics(role, requestCount(), failureCount(), fault.mode().name(),
            fault.revision(), restartCount, !restarting() && fault.mode() != Mode.ERROR && fault.mode() != Mode.INCOMPLETE,
            capacity == 0 ? null : capacity, capacity == 0 ? null : queueDepth);
    }

    static final long RESTART_MS = 250;
    private long restartCount;
    private long restartStarted;

    public synchronized boolean restarting() {
        return restartCount > 0 && System.nanoTime() - restartStarted < RESTART_MS * 1_000_000;
    }

    public synchronized long restartCount() { return restartCount; }

    public synchronized boolean restart() {
        if (restarting()) return false;
        set(Mode.NONE, 0);
        restartStarted = System.nanoTime();
        restartCount++;
        return true;
    }

    public void record(boolean failed) {
        if (!failed) advance();
        requests.incrementAndGet();
        if (failed) failures.incrementAndGet();
    }

    public long requestCount() { return requests.get(); }
    public long failureCount() { return failures.get(); }
}
