package com.opeshealth.medisentria.logistics;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.logistics.CommodityService.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/logistics/commodities")
class CommodityController {
    record ConversionBody(UUID conversionId, String productCode, String fromUnit, String baseUnit, BigDecimal factor) {}
    record DecisionBody(String decision, String approvalRef) {}
    record SnapshotBody(UUID snapshotId, String productCode, String lotRef, String locationRef, BigDecimal quantity, String unit, Instant observedAt, long sourceVersion, LocalDate expiryDate, BigDecimal avgDailyUse) {}
    record RedistributionBody(UUID requestId, String toLocationRef, BigDecimal baseQuantity, String reasonCode) {}
    record ResponseBody(String decision, String ref) {}
    record ReceiptBody(String receiptRef, BigDecimal receivedBaseQuantity) {}
    private final CommodityService service;
    CommodityController(CommodityService service) { this.service = service; }

    @GetMapping("/conversions") ResponseEntity<List<ConversionView>> conversions(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.conversionsPage(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/conversions") ConversionView propose(@AuthenticationPrincipal Jwt jwt, @RequestBody ConversionBody b) { return service.proposeConversion(Principal.from(jwt), b.conversionId(), b.productCode(), b.fromUnit(), b.baseUnit(), b.factor()); }
    @PostMapping("/conversions/{id}/decision") ConversionView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody b) { return service.decideConversion(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @GetMapping("/positions") CommodityService.Page positions(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String status, @RequestParam(required = false) String search,
        @RequestParam(required = false) LocalDate periodStart, @RequestParam(required = false) LocalDate periodEnd, @RequestParam(required = false) Integer cursor) {
        return service.positions(Principal.from(jwt), status, search, periodStart, periodEnd, cursor);
    }
    @PostMapping("/snapshots") SnapshotView receive(@AuthenticationPrincipal Jwt jwt, @RequestBody SnapshotBody b) {
        return service.receive(Principal.from(jwt), b.snapshotId(), b.productCode(), b.lotRef(), b.locationRef(), b.quantity(), b.unit(), b.observedAt(), b.sourceVersion(), b.expiryDate(), b.avgDailyUse());
    }
    @GetMapping("/snapshots/{id}") Detail detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/snapshots/{id}/redistributions") RedistributionView redistribute(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody RedistributionBody b) {
        return service.requestRedistribution(Principal.from(jwt), id, b.requestId(), b.toLocationRef(), b.baseQuantity(), b.reasonCode());
    }
    record PullBody(UUID runId, String sourceRef) {}
    @PostMapping("/source-pulls") PullView pull(@AuthenticationPrincipal Jwt jwt, @RequestBody PullBody b) { return service.pull(Principal.from(jwt), b.runId(), b.sourceRef()); }
    @GetMapping("/source-pulls") ResponseEntity<List<PullView>> pulls(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.pullsPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/redistributions") ResponseEntity<List<RedistributionView>> redistributions(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.redistributionsPage(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/redistributions/{id}/response") RedistributionView respond(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ResponseBody b) { return service.respond(Principal.from(jwt), id, b.decision(), b.ref()); }
    @PostMapping("/redistributions/{id}/receipt") RedistributionView receipt(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReceiptBody b) { return service.reconcileReceipt(Principal.from(jwt), id, b.receiptRef(), b.receivedBaseQuantity()); }
    @GetMapping("/days-of-stock") List<CommodityService.ProductDays> daysOfStock(@AuthenticationPrincipal Jwt jwt) { return service.daysOfStock(Principal.from(jwt)); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) LocalDate periodStart, @RequestParam(required = false) LocalDate periodEnd) {
        return service.report(Principal.from(jwt), periodStart, periodEnd);
    }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> export(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) LocalDate periodStart, @RequestParam(required = false) LocalDate periodEnd) { return exporter.csv(Principal.from(jwt), "commodity-report", "commodity_monitoring", () -> service.report(Principal.from(jwt), periodStart, periodEnd)); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}
