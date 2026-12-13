package org.safeir.live;

import static org.junit.jupiter.api.Assertions.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.safeir.execution.*;
import org.safeir.live.LiveRecoveryController.Evidence;
import org.safeir.model.Domain.Action;

class ExecutorTest {
    private Evidence sample(boolean complete, boolean unhealthy) {
        return new Evidence("orders", 5, unhealthy ? 5 : 0, unhealthy ? 1 : 0, 5, complete, unhealthy);
    }

    @Test void strictRequiresCompleteFailureAndReportsRejection() {
        var calls = new AtomicInteger();
        var strict = new StrictLabExecutor(target -> calls.incrementAndGet() == 1);
        assertFalse(strict.execute("orders", Action.RESTART_SERVICE, sample(true, false)).dispatched());
        assertFalse(strict.execute("orders", Action.RESTART_SERVICE, sample(false, true)).dispatched());
        assertTrue(strict.execute("orders", Action.RESTART_SERVICE, sample(true, true)).applied());
        var rejected = strict.execute("orders", Action.RESTART_SERVICE, sample(true, true));
        assertTrue(rejected.dispatched());
        assertFalse(rejected.applied());
        assertEquals(2, calls.get());
    }

    @Test void neitherProfileDispatchesExternalMismatchedOrUnsupportedOperations() {
        for (LabExecutor executor : new LabExecutor[]{new StrictLabExecutor(t -> fail()),
                new ExperimentalLabExecutor("test")}) {
            for (String target : new String[]{"https://example.org", "orders/../payments", "inventory", null})
                assertFalse(executor.execute(target, Action.RESTART_SERVICE, sample(true, true)).dispatched());
            for (Action action : Action.values())
                if (action != Action.RESTART_SERVICE)
                    assertFalse(executor.execute("orders", action, sample(true, true)).dispatched());
        }
    }

    @Test void experimentalStartupRequiresDistinctCredential() {
        var config = new ExecutorConfiguration();
        for (String token : new String[]{"", "setup", "review"})
            assertThrows(IllegalArgumentException.class, () -> config.executor(null,
                ExecutionProfile.EXPERIMENTAL_V3, token, "setup", "review"));
    }
}
