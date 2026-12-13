package org.safeir.lab;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(name = "lab.execution-profile", havingValue = "EXPERIMENTAL_V3")
@RequestMapping("/lab/admin/capacity")
public class CapacitySetupController {
    public record Setup(Integer capacity, Integer arrivals, Integer queueDepth) {}
    private final FaultState state;
    private final byte[] setup;

    public CapacitySetupController(FaultState state, @Value("${lab.token}") String token) {
        if (token.isBlank()) throw new IllegalArgumentException("Setup credential required");
        this.state = state;
        setup = token.getBytes(StandardCharsets.UTF_8);
    }

    private boolean authorized(String supplied) {
        return supplied != null && MessageDigest.isEqual(setup, supplied.getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping
    public ResponseEntity<Void> configure(@RequestHeader(value = "X-Lab-Token", required = false) String token,
                                          @RequestBody Setup body) {
        if (!authorized(token)) return ResponseEntity.status(403).build();
        if (body.capacity() == null || body.arrivals() == null || body.queueDepth() == null)
            return ResponseEntity.badRequest().build();
        try {
            state.configure(body.capacity(), body.arrivals(), body.queueDepth());
            return ResponseEntity.noContent().build();
        } catch (IllegalArgumentException invalid) {
            return ResponseEntity.badRequest().build();
        }
    }

    @PostMapping("/reset")
    public ResponseEntity<Void> reset(@RequestHeader(value = "X-Lab-Token", required = false) String token) {
        if (!authorized(token)) return ResponseEntity.status(403).build();
        state.resetModel();
        return ResponseEntity.noContent().build();
    }
}
