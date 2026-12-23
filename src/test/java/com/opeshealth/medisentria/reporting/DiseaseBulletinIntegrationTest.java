package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.reporting.DiseaseBulletinService.*;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Weekly bulletin: every disease by period, month and region, with the platform's disclosure rules. Invented data. */
class DiseaseBulletinIntegrationTest extends FoundationTestBase {
    @Autowired DiseaseBulletinService svc;
    @Autowired SurveillanceService surveillance;

    private UUID facility(UUID t, String code, String area) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn',current_date+365,?,'rep:syn','fixture')", t, f, code, area);
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", t, f);
        return f;
    }
    private void cases(UUID t, UUID f, String code, int n, int daysAgo, boolean overdue) {
        for (int i = 0; i < n; i++) {
            UUID s = UUID.randomUUID();
            adminSql("insert into case_signal(tenant_id,signal_id,facility_id,evidence_ref,source_version,patient_link,code_system,code_version,condition_code,event_time,ingested_by) values (?,?,?,?,'1',?,'ICD-10-WHO','2019',?,now()-make_interval(days=>?),'fixture')", t, s, f, "ev:" + s, "link:" + s, code, daysAgo);
            adminSql("insert into case_signal_event(tenant_id,signal_id,state,classification,actor) values (?,?,'CLASSIFIED',?,'fixture')", t, s, i % 2 == 0 ? "CONFIRMED" : "SUSPECTED");
            if (overdue) { UUID n1 = UUID.randomUUID(); adminSql("insert into notification(tenant_id,notification_id,signal_id,recipient_ref,legal_basis,deadline,notification_version,created_by) values (?,?,?,'authority:syn','basis',now()-interval '1 day',1,'fixture')", t, n1, s); adminSql("insert into notification_event(tenant_id,notification_id,state,actor) values (?,?,'DRAFT','fixture')", t, n1); }
        }
    }
    private static Disease of(Bulletin b, String code) { return b.diseases().stream().filter(d -> d.conditionCode().equals(code)).findFirst().orElseThrow(); }

    @Test void diseasesByPeriodAndPlaceWithSmallCountsWithheld() {
        UUID t = UUID.randomUUID(), v = UUID.randomUUID();
        adminSql("insert into geography_version(tenant_id,version_id,country_code,authority_ref,effective_from,source_hash,imported_by) values (?,?,'CM','authority:syn','2024-01-01',repeat('a',64),'fixture')", t, v);
        for (String r : List.of("R1", "R2")) adminSql("insert into geography_unit(tenant_id,version_id,code,level,name,parent_code,valid_from) values (?,?,?,'REGION',?,null,'2020-01-01')", t, v, r, "Name " + r);
        adminSql("insert into geography_event(tenant_id,version_id,state,actor,approval_ref) values (?,?,'PUBLISHED','fixture','fixture:approval')", t, v);
        UUID a = facility(t, "A-1", "R1"), b = facility(t, "B-1", "R2");
        String officer = subject("off"), local = subject("loc");
        grant(t, officer, "surveillance_officer", "disease_surveillance"); grant(t, local, "surveillance_officer", "disease_surveillance", "facility:" + b);
        cases(t, a, "A00", 12, 1, false); cases(t, b, "A00", 3, 1, true); cases(t, a, "A00", 6, 9, false); cases(t, a, "B05", 2, 2, false);
        Bulletin x = svc.bulletin(principal(t, officer), LocalDate.now().minusDays(6), LocalDate.now());
        assertEquals(List.of("Name R1", "Name R2"), x.places()); assertFalse(x.exact()); assertEquals("FRESH", x.freshness());
        Disease cholera = of(x, "A00"), measles = of(x, "B05");
        assertEquals(new AreaDisclosure.Cell(15L, "OK"), cholera.cases()); assertEquals(new AreaDisclosure.Cell(5L, "OK"), cholera.before());
        assertEquals(List.of(new AreaDisclosure.Cell(10L, "OK"), new AreaDisclosure.Cell(null, "SUPPRESSED")), cholera.places(), "rounded to five, and three cases stay withheld");
        assertEquals(3L, cholera.overdue().value()); assertEquals(12, cholera.trend().size()); assertEquals("SUPPRESSED", measles.cases().status()); assertNull(measles.cases().value());
        // Somebody of one facility sees only that facility, exactly.
        Bulletin own = svc.bulletin(principal(t, local), null, null);
        assertTrue(own.exact()); assertEquals(List.of("Name R2"), own.places()); assertEquals(3L, of(own, "A00").cases().value()); assertEquals(1, own.diseases().size());
        assertEquals(23, surveillance.signalsTotal(principal(t, officer), null, ListFilter.NONE)); assertEquals(3, surveillance.signalsTotal(principal(t, local), "CLASSIFIED", ListFilter.NONE)); assertEquals(2, surveillance.signalsTotal(principal(t, officer), null, new ListFilter(null, null, null, "b05")));
    }

    @Test void withoutThePermissionNothing() {
        UUID t = UUID.randomUUID();
        assertThrows(FoundationExceptions.Denied.class, () -> svc.bulletin(principal(t, subject("nobody")), null, null));
        String o = subject("o"); grant(t, o, "surveillance_officer", "disease_surveillance");
        assertThrows(IllegalArgumentException.class, () -> svc.bulletin(principal(t, o), LocalDate.now().minusYears(2), LocalDate.now()));
        assertThrows(IllegalArgumentException.class, () -> svc.bulletin(principal(t, o), null, LocalDate.now().plusDays(1)));
    }
}
