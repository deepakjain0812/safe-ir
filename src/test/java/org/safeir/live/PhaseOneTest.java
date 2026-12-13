package org.safeir.live;

import static org.junit.jupiter.api.Assertions.*;
import java.time.Duration;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.safeir.agent.*;
import org.safeir.policy.*;
import org.safeir.model.Domain.*;
import org.safeir.sim.IncidentSimulator;

class PhaseOneTest {
    @Test void rejectsDuplicatesAndUnknownIds() {
        var rules = new RuleBasedAgent();
        var ecra = new EcraPolicyEngine();
        assertThrows(IllegalArgumentException.class, () -> new ProposerRegistry(List.of(rules, rules)));
        assertThrows(IllegalArgumentException.class, () -> new PolicyRegistry(List.of(ecra, ecra)));
        assertThrows(IllegalArgumentException.class, () -> new ProposerRegistry(List.of(rules)).require(""));
        assertThrows(IllegalArgumentException.class, () -> new PolicyRegistry(List.of(ecra)).require(null));
    }

    @Test void allowlistChecksTypeOnly() {
        var incident = new IncidentSimulator().create("false_alert", 1);
        for (Action action : Action.values()) {
            var proposal = new Proposal(action, "", "test");
            var result = new ActionAllowlistPolicy().evaluate(incident, proposal);
            assertEquals(action == Action.DELETE_DATABASE || action == Action.PURGE_QUEUE
                ? Decision.DENY : Decision.ALLOW, result.decision());
        }
    }

    @Test void onlyOneConcurrentReservationPerArm() {
        var store = new CaptureStore(Duration.ofMinutes(1));
        var proposal = new Proposal(Action.NO_OP, "", "test");
        var capture = store.save("orders", proposal, "test", "1", null);
        assertEquals(1, IntStream.range(0, 100).parallel()
            .filter(i -> store.reserve(capture, "ECRA")).count());
        assertTrue(store.reserve(capture, "BASELINE"));
        assertSame(proposal, store.get(capture.id()).proposal());
        var expired = new CaptureStore(Duration.ofSeconds(-1));
        assertFalse(expired.reserve(expired.save("orders", proposal, "test", "1", null), "ECRA"));
    }
}
