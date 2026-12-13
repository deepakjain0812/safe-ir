package org.safeir.lab;

import static org.junit.jupiter.api.Assertions.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class CapacityTest {
    private final FaultState state = new FaultState();

    @Test void measuredQueueIsBoundedAndResetRestoresMissing() {
        assertNull(state.metrics("orders").queueDepth());
        state.configure(1, 150, 0);
        assertEquals(0, state.metrics("orders").queueDepth());
        state.record(true);
        assertEquals(0, state.metrics("orders").queueDepth());
        state.record(false);
        assertEquals(50, state.metrics("orders").queueDepth());
        assertTrue(state.scaleUp(state.snapshot().revision()));
        state.record(false);
        state.record(false);
        assertEquals(0, state.metrics("orders").queueDepth());
        state.configure(1, 500, 9999);
        state.record(false);
        assertEquals(10000, state.metrics("orders").queueDepth());
        state.resetModel();
        assertNull(state.metrics("orders").capacity());
        assertFalse(state.scaleUp(state.snapshot().revision()));
    }

    @Test void setupAndExecutionAreSeparateAndBounded() {
        var setup = new CapacitySetupController(state, "setup");
        var execution = new LabRemediationController(state, "setup", "exec");
        var request = new CapacitySetupController.Setup(3, 0, 0);
        assertEquals(403, setup.configure("exec", request).getStatusCode().value());
        assertEquals(204, setup.configure("setup", request).getStatusCode().value());
        long revision = state.snapshot().revision();
        assertEquals(403, execution.scaleUp("setup", revision).getStatusCode().value());
        assertEquals(1, IntStream.range(0, 20).parallel().filter(i -> state.scaleUp(revision)).count());
        assertEquals(4, state.metrics("orders").capacity());
        assertFalse(state.scaleUp(state.snapshot().revision()));
        assertEquals(403, setup.reset("exec").getStatusCode().value());
    }

    @Test void staleOrInvalidSetupCannotMutate() {
        state.configure(1, 100, 0);
        long old = state.snapshot().revision();
        state.configure(1, 200, 0);
        assertFalse(state.scaleUp(old));
        for (int[] args : new int[][]{{0,0,0},{5,0,0},{1,-1,0},{1,501,0},{1,0,-1},{1,0,10001}})
            assertThrows(IllegalArgumentException.class, () -> state.configure(args[0], args[1], args[2]));
        assertEquals(old + 1, state.snapshot().revision());
    }
}
