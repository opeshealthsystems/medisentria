package com.opeshealth.medisentria.foundation.audit;

import com.opeshealth.medisentria.foundation.Principal;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/foundation/audit")
class AuditController {
    private final AuditReviewService review;
    AuditController(AuditReviewService review) { this.review = review; }
    @GetMapping("/events") List<AuditService.Row> events(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "0") long afterSeq, @RequestParam(defaultValue = "100") int limit) {
        return review.export(Principal.from(jwt), afterSeq, limit);
    }
    @GetMapping("/verification") AuditService.Verification verify(@AuthenticationPrincipal Jwt jwt) { return review.verify(Principal.from(jwt)); }
    @GetMapping("/coverage") AuditService.Coverage coverage(@AuthenticationPrincipal Jwt jwt) { return review.coverage(Principal.from(jwt)); }
    @GetMapping("/figures") AuditService.Figures figures(@AuthenticationPrincipal Jwt jwt) { return review.figures(Principal.from(jwt)); }
}
