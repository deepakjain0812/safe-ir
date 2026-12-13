package org.safeir.lab;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ApprovedScaleTest {
    @Test void tokenDeadlineRevisionAndKeyAreEnforcedTogether() {
        var state = new FaultState();
        state.configure(1, 150, 1500);
        var api = new LabRemediationController(state, "setup", "execution");
        var id = UUID.randomUUID();
        long revision = state.snapshot().revision();
        long expiry = System.currentTimeMillis() + 60000;
        assertEquals(403, api.approvedScale("setup", revision, id, expiry).getStatusCode().value());
        assertFalse(state.approvedScale(revision, id, System.currentTimeMillis()));
        assertFalse(state.approvedScale(revision - 1, id, expiry));
        assertTrue(state.approvedScale(revision, id, expiry));
        assertFalse(state.approvedScale(revision + 1, id, expiry));
        assertFalse(state.approvedScale(revision, UUID.randomUUID(), expiry));
        assertEquals(2, state.metrics("orders").capacity());
    }
}
