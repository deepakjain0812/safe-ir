package org.safeir.evidence;

public interface EvidenceCollector {
    EvidenceSnapshot collect(String service);
}
