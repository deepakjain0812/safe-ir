package org.safeir.approval;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.*;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.safeir.evidence.*;
import org.safeir.execution.*;
import org.safeir.live.CaptureStore;
import org.safeir.live.LiveRecoveryController.*;
import org.safeir.model.Domain.*;
import org.safeir.policy.*;

class ApprovalServiceTest {
    private final CaptureStore store = new CaptureStore(Duration.ofMinutes(1));
    private final EvidenceCollector collector = mock(EvidenceCollector.class);
    private final LabExecutor executor = mock(LabExecutor.class);
    private final EcraPolicyEngine policy = spy(new EcraPolicyEngine());
    private final Clock clock = mock(Clock.class);
    private final ApprovalService service = new ApprovalService(store, new PolicyRegistry(List.of(policy)),
        collector, executor, clock);
    private final EvidenceSnapshot initial = sample(7, 1800, 1);
    private final CaptureStore.Captured capture = store.save("orders",
        new Proposal(Action.SCALE_UP, "", "rules"), "rules", "1", initial);
    private final ApprovalDecisionRequest yes = new ApprovalDecisionRequest(capture.id(), true, "reviewed");

    private EvidenceSnapshot sample(long revision, int depth, int capacity) {
        var evidence = new Evidence("orders", 5, 0, 0, 1, true, false, true, revision, 0L, depth, capacity);
        return new EvidenceSnapshot(evidence, List.of(), true, revision, depth, capacity);
    }

    ApprovalServiceTest() {
        when(clock.instant()).thenReturn(capture.created());
        when(executor.profile()).thenReturn(ExecutionProfile.EXPERIMENTAL_V3);
        service.open(capture, initial.chain(), policy);
        when(collector.collect("orders")).thenReturn(initial, sample(8, 1500, 2));
        when(executor.approvedScale("orders", initial.chain(), capture.id(), store.expiresAt(capture)))
            .thenReturn(new ExecutionResult(true, true, null));
    }

    @Test void concurrentDecisionsHaveOneWinner() {
        var statuses = IntStream.range(0, 16).parallel()
            .map(i -> service.decide(yes).getStatusCode().value()).sorted().toArray();
        assertEquals(200, statuses[0]);
        assertEquals(409, statuses[1]);
        assertTrue(service.get(capture.id()).verified());
        verify(executor, times(1)).approvedScale(any(), any(), any(), any());
    }

    @Test void staleEvenWhenPolicyStillRequiresApproval() {
        when(collector.collect("orders")).thenReturn(sample(8, 1900, 1));
        invalidated();
    }

    @Test void freshDenialAtSameRevision() {
        when(collector.collect("orders")).thenReturn(sample(7, 0, 1));
        invalidated();
    }

    @Test void versionChangeInvalidates() {
        when(policy.version()).thenReturn("changed");
        invalidated();
        verifyNoInteractions(collector);
    }

    private void invalidated() {
        service.decide(yes);
        assertEquals("INVALIDATED", service.get(capture.id()).status());
        verify(executor, never()).approvedScale(any(), any(), any(), any());
    }

    @Test void expiresWhileResampling() {
        when(collector.collect("orders")).thenAnswer(invocation -> {
            when(clock.instant()).thenReturn(store.expiresAt(capture));
            return initial;
        });
        assertEquals(409, service.decide(yes).getStatusCode().value());
        assertEquals("EXPIRED", service.get(capture.id()).status());
        verify(executor, never()).approvedScale(any(), any(), any(), any());
    }

    @Test void rejectionConsumesApprovalWithoutProbing() {
        service.decide(new ApprovalDecisionRequest(capture.id(), false, "reject"));
        assertEquals(409, service.decide(yes).getStatusCode().value());
        verifyNoInteractions(collector);
        verify(executor, never()).approvedScale(any(), any(), any(), any());
    }

    @Test void verificationFailureDoesNotRetryOrEraseAppliedOutcome() {
        when(collector.collect("orders")).thenReturn(initial).thenThrow(new IllegalStateException());
        service.decide(yes);
        assertTrue(service.get(capture.id()).applied());
        assertFalse(service.get(capture.id()).verified());
        assertEquals(409, service.decide(yes).getStatusCode().value());
    }
}
