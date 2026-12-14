package org.safeir.lab;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(name = "lab.execution-profile", havingValue = "EXPERIMENTAL_V3")
public class LabRemediationController {
    private final FaultState state;
    private final byte[] credential;

    public LabRemediationController(FaultState state, @Value("${lab.token}") String setup,
                                    @Value("${lab.execution-token}") String token) {
        if (token.isBlank() || token.equals(setup))
            throw new IllegalArgumentException("Distinct execution credential required");
        this.state = state;
        this.credential = token.getBytes(StandardCharsets.UTF_8);
    }

    @PostMapping("/lab/remediation/scale-up")
    public ResponseEntity<Void> scaleUp(
            @RequestHeader(value = "X-Execution-Token", required = false) String supplied,
            @RequestHeader("X-State-Revision") long revision) {
        if (!authorized(supplied)) return ResponseEntity.status(403).build();
        if (!state.scaleUp(revision)) return ResponseEntity.status(409).build();
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/lab/remediation/approved-scale-up")
    public ResponseEntity<Void> approvedScale(
            @RequestHeader(value = "X-Execution-Token", required = false) String supplied,
            @RequestHeader("X-State-Revision") long revision,
            @RequestHeader("Idempotency-Key") java.util.UUID captureId,
            @RequestHeader("X-Approval-Expires") long expires) {
        if (!authorized(supplied)) return ResponseEntity.status(403).build();
        if (!state.approvedScale(revision, captureId, expires)) return ResponseEntity.status(409).build();
        return ResponseEntity.noContent().build();
    }

    private boolean authorized(String supplied) {
        return supplied != null && MessageDigest.isEqual(credential, supplied.getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping("/lab/remediation/restart")
    public ResponseEntity<Void> restart(
            @RequestHeader(value = "X-Execution-Token", required = false) String supplied)
            throws InterruptedException {
        if (!authorized(supplied))
            return ResponseEntity.status(403).build();
        if (!state.restart()) return ResponseEntity.status(409).build();
        // The monotonic deadline ends the effect even if this request disconnects.
        Thread.sleep(FaultState.RESTART_MS);
        return ResponseEntity.noContent().build();
    }
}
