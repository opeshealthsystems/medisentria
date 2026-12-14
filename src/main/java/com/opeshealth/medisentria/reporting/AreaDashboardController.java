package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.reporting.AreaDashboardService.View;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/dashboard")
class AreaDashboardController {
    private final AreaDashboardService service;
    AreaDashboardController(AreaDashboardService service) { this.service = service; }

    @GetMapping("/facility") View facility(@AuthenticationPrincipal Jwt jwt) { return service.facility(Principal.from(jwt)); }
    @GetMapping("/district") View district(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String area) { return service.district(Principal.from(jwt), area); }
    @GetMapping("/region") View region(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String area) { return service.region(Principal.from(jwt), area); }
}
