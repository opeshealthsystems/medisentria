package com.opeshealth.medisentria.forms;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.forms.FormService.*;
import java.util.List;
import org.springframework.http.ResponseEntity;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/administration/forms")
class FormController {
    record FormBody(UUID formId, String formKey, int version, List<FieldDef> fields) {}
    record DecideBody(String decision, String approvalRef) {}
    record ResponseBody(UUID responseId, Map<String, String> answers) {}
    private final FormService service;
    FormController(FormService service) { this.service = service; }

    @PostMapping("/definitions") FormView propose(@AuthenticationPrincipal Jwt jwt, @RequestBody FormBody b) { return service.propose(Principal.from(jwt), b.formId(), b.formKey(), b.version(), b.fields()); }
    @GetMapping("/definitions") ResponseEntity<List<FormView>> forms(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.formsPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/definitions/{id}") FormView form(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/definitions/{id}/decision") FormView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecideBody b) { return service.decide(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @PostMapping("/definitions/{id}/responses") ResponseView submit(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ResponseBody b) { return service.submit(Principal.from(jwt), b.responseId(), id, b.answers()); }
    @GetMapping("/definitions/{id}/responses") ResponseEntity<List<ResponseView>> responses(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.responsesPage(Principal.from(jwt), id, cursor, limit).response(); }
    @GetMapping("/responses/{id}") ResponseView response(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.responseDetail(Principal.from(jwt), id); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) {
        return exporter.csv(Principal.from(jwt), "forms-report", "form_collection", () -> service.report(Principal.from(jwt)));
    }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}
