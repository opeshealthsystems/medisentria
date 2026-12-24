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
    private final DashboardExploreService trends;
    AreaDashboardController(AreaDashboardService service, DashboardExploreService trends) { this.service = service; this.trends = trends; }

    @GetMapping("/trends") DashboardExploreService.Trends trends(@AuthenticationPrincipal Jwt jwt, @RequestParam String level, @RequestParam(required = false) String area) { return trends.trends(Principal.from(jwt), level, area); }

    @GetMapping("/facility") View facility(@AuthenticationPrincipal Jwt jwt) { return service.facility(Principal.from(jwt)); }
    @GetMapping("/district") View district(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String area) { return service.district(Principal.from(jwt), area); }
    @GetMapping("/region") View region(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String area) { return service.region(Principal.from(jwt), area); }
}
