package com.opeshealth.medisentria.forms;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.forms.FormService.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-11-T01..T03 against PostgreSQL. Synthetic data only. */
class FormServiceIntegrationTest extends FoundationTestBase {
    @Autowired FormService svc;

    private record Ctx(UUID tenant, String admin, String reviewer, String collector) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("adm"), subject("rev"), subject("col"));
        grant(t, c.admin(), "form_admin", "form_collection"); grant(t, c.reviewer(), "clinical_reviewer", "form_collection"); grant(t, c.collector(), "data_collector", "form_collection");
        return c;
    }
    private static FieldDef field(String id, String type, boolean req) { return new FieldDef(id, type, req, "English " + id, "Français " + id, null, null, null, null, null, null); }
    private static List<FieldDef> fields() {
        return List.of(field("visit_date", "DATE", true), new FieldDef("age_years", "NUMBER", true, "Age", "Âge", null, BigDecimal.ZERO, new BigDecimal("120"), null, null, null),
            new FieldDef("fever", "CHOICE", true, "Fever", "Fièvre", List.of("YES", "NO"), null, null, null, null, null), new FieldDef("fever_days", "NUMBER", true, "Days of fever", "Jours de fièvre", null, null, null, "fever", "YES", null));
    }
    private UUID published(Ctx c, String key, int version, List<FieldDef> f) {
        UUID id = UUID.randomUUID(); svc.propose(c.as(c.admin()), id, key, version, f); svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:form"); return id;
    }

    @Test void designReviewPublishAndCollect() { // CORE-11-T01
        Ctx c = ctx(); UUID id = UUID.randomUUID();
        var v = svc.propose(c.as(c.admin()), id, "FEVER_VISIT", 1, fields());
        assertEquals("PROPOSED", v.state()); assertEquals(v, svc.propose(c.as(c.admin()), id, "FEVER_VISIT", 1, fields()), "replay changes nothing");
        assertEquals("Fièvre", v.fields().get(2).labelFr());
        assertEquals("APPROVED", svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:1").state());
        UUID r = UUID.randomUUID(); Map<String, String> answers = Map.of("visit_date", "2026-12-01", "age_years", "34", "fever", "YES", "fever_days", "3");
        var resp = svc.submit(c.as(c.collector()), r, id, answers);
        assertEquals(1, resp.version()); assertEquals("FEVER_VISIT", resp.formKey()); assertEquals(answers, resp.answers());
        assertEquals(resp, svc.submit(c.as(c.collector()), r, id, answers), "a retried submission is not stored twice");
        assertEquals(1, svc.detail(c.as(c.admin()), id).responses());
        var rep = svc.report(c.as(c.reviewer()));
        assertEquals(1L, rep.responsesByVersion().get("FEVER_VISIT v1")); assertEquals(1L, rep.formsByState().get("APPROVED"));
    }

    @Test void identifiersAreDeclaredResponsesCheckedRetiredVersionsStopAndOldResponsesKeepTheirVersion() { // CORE-11-T02
        Ctx c = ctx();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.propose(c.as(c.admin()), UUID.randomUUID(), "SNEAKY", 1, List.of(field("patient_name", "TEXT", true))), "a name hidden in a free-text field");
        assertEquals(1, denials(c.tenant(), "IDENTIFIER_MUST_BE_DECLARED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.propose(c.as(c.admin()), UUID.randomUUID(), "NOJUST", 1, List.of(field("patient_name", "IDENTIFIER", true))));
        assertEquals(1, denials(c.tenant(), "IDENTIFIER_NEEDS_JUSTIFICATION"));
        UUID v1 = published(c, "FEVER_VISIT", 1, fields());
        UUID old = UUID.randomUUID(); svc.submit(c.as(c.collector()), old, v1, Map.of("visit_date", "2026-12-01", "age_years", "5", "fever", "NO"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.submit(c.as(c.collector()), UUID.randomUUID(), v1, Map.of("visit_date", "2026-12-01", "age_years", "500", "fever", "NO")));
        assertEquals(1, denials(c.tenant(), "OUT_OF_RANGE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.submit(c.as(c.collector()), UUID.randomUUID(), v1, Map.of("visit_date", "2026-12-01", "age_years", "5", "fever", "NO", "fever_days", "2")), "an answer to a hidden question");
        assertEquals(1, svc.responses(c.as(c.admin()), v1).size(), "nothing from a refused response is stored");
        UUID draft = UUID.randomUUID(); svc.propose(c.as(c.admin()), draft, "DRAFT_FORM", 1, fields());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.submit(c.as(c.collector()), UUID.randomUUID(), draft, Map.of("visit_date", "2026-12-01", "age_years", "5", "fever", "NO")), "an unpublished form collects nothing");
        String both = subject("both"); grant(c.tenant(), both, "form_admin", "form_collection"); grant(c.tenant(), both, "clinical_reviewer", "form_collection");
        UUID mine = UUID.randomUUID(); svc.propose(c.as(both), mine, "MINE", 1, fields());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(both), mine, "APPROVE", "approval:self"));
        assertEquals(1, denials(c.tenant(), "SELF_REVIEW_FORM"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(principal(c.tenant(), c.reviewer(), false), mine, "APPROVE", "approval:nomfa"));
        // A new version replaces the old; the old is retired; old responses still point at version 1.
        List<FieldDef> next = new java.util.ArrayList<>(fields()); next.add(field("notes", "TEXT", false));
        UUID v2 = published(c, "FEVER_VISIT", 2, next);
        assertEquals("RETIRED", svc.decide(c.as(c.reviewer()), v1, "RETIRE", "approval:retire").state());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.submit(c.as(c.collector()), UUID.randomUUID(), v1, Map.of("visit_date", "2026-12-02", "age_years", "5", "fever", "NO")));
        assertEquals(1, denials(c.tenant(), "FORM_RETIRED"));
        assertEquals(1, svc.responseDetail(c.as(c.admin()), old).version(), "the old response keeps the exact version it was captured on");
        assertEquals(2, svc.submit(c.as(c.collector()), UUID.randomUUID(), v2, Map.of("visit_date", "2026-12-02", "age_years", "5", "fever", "NO", "notes", "ok")).version());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.propose(c.as(c.admin()), UUID.randomUUID(), "FEVER_VISIT", 2, fields()), "a version number is never reused");
    }

    @Test void replaysAreIdempotentAndTenantsAreIsolated() { // CORE-11-T03
        Ctx a = ctx(), b = ctx(); UUID id = published(a, "FEVER_VISIT", 1, fields());
        UUID r = UUID.randomUUID(); Map<String, String> ans = Map.of("visit_date", "2026-12-01", "age_years", "5", "fever", "NO");
        svc.submit(a.as(a.collector()), r, id, ans);
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.submit(a.as(a.collector()), r, id, Map.of("visit_date", "2026-12-02", "age_years", "5", "fever", "NO")), "same id, different content");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.admin()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.submit(b.as(b.collector()), UUID.randomUUID(), id, ans), "another tenant's form is not usable");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.responseDetail(b.as(b.admin()), r));
        assertTrue(svc.forms(b.as(b.admin())).isEmpty());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.submit(a.as(a.reviewer()), UUID.randomUUID(), id, ans), "reviewers do not collect");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.propose(a.as(a.collector()), UUID.randomUUID(), "X", 1, fields()));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.forms(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
    }
}
