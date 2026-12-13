package org.safeir.lab;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class RemediationTest {
    @Test void distinctCredentialsRequired() throws Exception {
        var state = new FaultState();
        for (String invalid : new String[]{"", "setup"})
            assertThrows(IllegalArgumentException.class,
                () -> new LabRemediationController(state, "setup", invalid));
        var api = new LabRemediationController(state, "setup", "execution");
        assertEquals(403, api.restart(null).getStatusCode().value());
        assertEquals(403, api.restart("setup").getStatusCode().value());
        assertEquals(0, state.restartCount());
        assertEquals(204, api.restart("execution").getStatusCode().value());
        assertEquals(1, state.restartCount());
        assertFalse(state.restarting());
    }

    @Test void interruptionIsObservableAndCannotBeExtendedByOverlap() {
        var state = new FaultState();
        var service = new LabController(state, "inventory", "");
        assertTrue(state.restart());
        assertFalse(state.restart());
        assertEquals(503, service.work().getStatusCode().value());
        assertEquals(1, state.restartCount());
        assertEquals(1, state.snapshot().revision());
    }
}
