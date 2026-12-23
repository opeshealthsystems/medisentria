package com.opeshealth.medisentria.foundation.audit;

import com.opeshealth.medisentria.foundation.Gate;
import com.opeshealth.medisentria.foundation.Principal;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Scoped evidence export, integrity verification and coverage report (CORE-17), behind deny-by-default grants. */
@Service
public class AuditReviewService {
    public static final Gate.Requirement REVIEW = Gate.Requirement.of(Set.of("auditor", "privacy_officer"), Set.of("audit_review"), false);
    private final AuditService audit;
    private final Gate gate;
    public AuditReviewService(AuditService audit, Gate gate) { this.audit = audit; this.gate = gate; }

    @Transactional(readOnly = false)
    public List<AuditService.Row> export(Principal p, long afterSeq, int limit) {
        gate.require(p, "AUDIT_EXPORT", REVIEW);
        return audit.export(p.scope(), afterSeq, limit);
    }
    @Transactional(readOnly = false)
    public AuditService.Verification verify(Principal p) {
        gate.require(p, "AUDIT_VERIFY", REVIEW);
        return audit.verify(p.scope());
    }
    @Transactional(readOnly = false)
    public AuditService.Coverage coverage(Principal p) {
        gate.require(p, "AUDIT_COVERAGE", REVIEW);
        return audit.coverage(p.scope());
    }

    @Transactional(readOnly = false)
    public AuditService.Figures figures(Principal p) {
        gate.require(p, "AUDIT_COVERAGE", REVIEW);
        return audit.figures(p.scope());
    }
}
