package com.opeshealth.medisentria.analytics;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.analytics.ForecastingService.*;
import com.opeshealth.medisentria.foundation.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/analytics/forecasting")
class ForecastingController {
    record DecideBody(String decision, String approvalRef, String reason) {}
    record MonitorBody(UUID monitoringId, List<Double> actuals) {}
    private final ForecastingService service;
    ForecastingController(ForecastingService service) { this.service = service; }

    @PostMapping("/series") SeriesView registerSeries(@AuthenticationPrincipal Jwt jwt, @RequestBody SeriesCommand b) { return service.registerSeries(Principal.from(jwt), b); }
    @GetMapping("/series") ResponseEntity<List<SeriesView>> listSeries(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.listSeriesPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/series/{id}") SeriesView series(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.seriesDetail(Principal.from(jwt), id); }

    @PostMapping("/models") ModelView propose(@AuthenticationPrincipal Jwt jwt, @RequestBody ModelCommand b) { return service.proposeModel(Principal.from(jwt), b); }
    @GetMapping("/models") ResponseEntity<List<ModelView>> listModels(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.listModelsPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/models/{id}") ModelView model(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.model(Principal.from(jwt), id); }
    @PostMapping("/models/{id}/decision") ModelView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecideBody b) { return service.decide(Principal.from(jwt), id, b.decision(), b.approvalRef(), b.reason()); }

    @PostMapping("/runs") RunView run(@AuthenticationPrincipal Jwt jwt, @RequestBody RunCommand b) { return service.run(Principal.from(jwt), b); }
    @GetMapping("/runs") ResponseEntity<List<RunView>> listRuns(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.listRunsPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/runs/{id}") RunView runDetail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.runDetail(Principal.from(jwt), id); }
    @PostMapping("/runs/{id}/monitoring") RunView monitor(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody MonitorBody b) { return service.monitor(Principal.from(jwt), new MonitorCommand(b.monitoringId(), id, b.actuals())); }

    @GetMapping("/records/{id}") RecordView record(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.record(Principal.from(jwt), id); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) {
        return exporter.csv(Principal.from(jwt), "forecasting-report", "forecasting", () -> service.report(Principal.from(jwt)));
    }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}
