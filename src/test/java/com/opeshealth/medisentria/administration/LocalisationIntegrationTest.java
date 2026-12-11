package com.opeshealth.medisentria.administration;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.administration.LocalisationService.*;
import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-24-T01..T03 against PostgreSQL. Synthetic data only. */
class LocalisationIntegrationTest extends FoundationTestBase {
    @Autowired LocalisationService svc;

    private record Ctx(UUID tenant, String steward, String reviewer, String outsider) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("loc"), subject("rev"), subject("out"));
        grant(t, c.steward(), "localisation_steward", "localisation"); grant(t, c.reviewer(), "government_reviewer", "localisation");
        grant(t, c.outsider(), "epi_officer", "immunisation_programme");
        return c;
    }
    private ReleaseView ready(Ctx c, String policy, String version) {
        UUID id = UUID.randomUUID();
        svc.draft(c.as(c.steward()), id, policy, version, "calendar:cm-2027", null, null, null);
        svc.addLabel(c.as(c.steward()), id, "nav.home", "en-CM", "Home");
        svc.addLabel(c.as(c.steward()), id, "nav.home", "fr-CM", "Accueil");
        return svc.addCalendarDay(c.as(c.steward()), id, LocalDate.of(2027, 5, 20), "National Day", "Fete nationale");
    }

    @Test void draftValidateApproveActivateAndSupersede() { // CORE-24-T01
        Ctx c = ctx();
        var d = ready(c, "policy:cm-ui", "2027.1");
        assertEquals("DRAFT", d.status()); assertEquals("Africa/Douala", d.timezone()); assertEquals("XAF", d.currency()); assertEquals(0, d.currencyMinorUnits()); assertEquals("CM", d.jurisdiction());
        assertEquals(2, d.labels().size()); assertEquals(1, d.calendar().size()); assertTrue(d.missingTranslations().isEmpty()); assertNotNull(d.createdAtDouala());
        assertEquals("SUBMITTED", svc.submit(c.as(c.steward()), d.releaseId()).status());
        var a = svc.decide(c.as(c.reviewer()), d.releaseId(), "APPROVE", "approval:loc-1", null);
        assertEquals("APPROVED", a.status()); assertEquals("approval:loc-1", a.approvalRef()); assertFalse(a.current());
        var act = svc.activate(c.as(c.reviewer()), d.releaseId());
        assertEquals("ACTIVE", act.status()); assertTrue(act.current()); assertEquals(3, act.events().size()); assertNotNull(act.events().getLast().atDouala());
        var r1 = svc.report(c.as(c.steward()));
        assertEquals(1, r1.releases()); assertEquals(1, r1.active()); assertEquals(0, r1.policiesDrifted()); assertEquals(0, r1.missingTranslations());
        // A newer version drafted but not yet active is drift; activating it supersedes the previous one.
        var d2 = ready(c, "policy:cm-ui", "2027.2");
        svc.addLabel(c.as(c.steward()), d2.releaseId(), "nav.reports", "en-CM", "Reports");
        var r2 = svc.report(c.as(c.reviewer()));
        assertEquals(1, r2.policiesDrifted()); assertEquals(1, r2.missingTranslations(), "the French text is missing, not counted as present");
        svc.addLabel(c.as(c.steward()), d2.releaseId(), "nav.reports", "fr-CM", "Rapports");
        svc.submit(c.as(c.steward()), d2.releaseId()); svc.decide(c.as(c.reviewer()), d2.releaseId(), "APPROVE", "approval:loc-2", null);
        assertTrue(svc.activate(c.as(c.reviewer()), d2.releaseId()).current());
        var old = svc.detail(c.as(c.steward()), d.releaseId());
        assertEquals("ACTIVE", old.status()); assertFalse(old.current(), "superseded");
        assertEquals(0, svc.report(c.as(c.reviewer())).policiesDrifted());
        assertEquals(1, svc.list(c.as(c.steward()), "ACTIVE", "2027.2").size());
    }

    @Test void jurisdictionTranslationAndIndependenceInvariants() { // CORE-24-T02
        Ctx c = ctx();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.draft(c.as(c.steward()), UUID.randomUUID(), "policy:x", "1", "calendar:x", null, "Europe/Paris", null));
        assertEquals(1, denials(c.tenant(), "UNSUPPORTED_TIMEZONE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.draft(c.as(c.steward()), UUID.randomUUID(), "policy:x", "1", "calendar:x", null, null, "EUR"));
        assertEquals(1, denials(c.tenant(), "UNSUPPORTED_CURRENCY"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.draft(c.as(c.steward()), UUID.randomUUID(), "policy:x", "1", "calendar:x", "FR", null, null));
        assertEquals(1, denials(c.tenant(), "UNSUPPORTED_JURISDICTION"));
        assertThrows(Exception.class, () -> adminSql("insert into loc_release(tenant_id,release_id,policy_ref,version,jurisdiction,timezone,currency,currency_minor_units,calendar_ref,drafted_by) values (?,?,'p','1','CM','Africa/Douala','XAF',2,'c','x')", c.tenant(), UUID.randomUUID()), "XAF has no minor unit");
        UUID id = UUID.randomUUID();
        svc.draft(c.as(c.steward()), id, "policy:y", "1", "calendar:y", "CM", "Africa/Douala", "XAF");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.submit(c.as(c.steward()), id));
        assertEquals(1, denials(c.tenant(), "NO_LABELS"));
        svc.addLabel(c.as(c.steward()), id, "nav.home", "en-CM", "Home");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.submit(c.as(c.steward()), id));
        assertEquals(1, denials(c.tenant(), "MISSING_TRANSLATIONS"));
        assertThrows(IllegalArgumentException.class, () -> svc.addLabel(c.as(c.steward()), id, "nav.home", "de-DE", "Startseite"), "only English and French");
        svc.addLabel(c.as(c.steward()), id, "nav.home", "fr-CM", "Accueil");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.activate(c.as(c.reviewer()), id), "not approved");
        assertEquals(1, denials(c.tenant(), "RELEASE_NOT_APPROVED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:early", null), "not submitted");
        assertEquals(1, denials(c.tenant(), "RELEASE_NOT_SUBMITTED"));
        svc.submit(c.as(c.steward()), id);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.addLabel(c.as(c.steward()), id, "nav.more", "en-CM", "More"), "frozen while under review");
        assertEquals(1, denials(c.tenant(), "RELEASE_NOT_EDITABLE"));
        // The drafter, even if also a reviewer, never decides their own release; step-up is required.
        grant(c.tenant(), c.steward(), "government_reviewer", "localisation");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.steward()), id, "APPROVE", "approval:self", null));
        assertEquals(1, denials(c.tenant(), "SELF_APPROVAL"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(principal(c.tenant(), c.reviewer(), false), id, "APPROVE", "approval:nomfa", null), "step-up required");
        assertThrows(IllegalArgumentException.class, () -> svc.decide(c.as(c.reviewer()), id, "RETURN", null, null), "a return needs a reason");
        assertEquals("RETURNED", svc.decide(c.as(c.reviewer()), id, "RETURN", null, "wording_review").status());
        assertEquals("RETURNED", svc.addCalendarDay(c.as(c.steward()), id, LocalDate.of(2027, 2, 11), "Youth Day", "Fete de la jeunesse").status(), "editable again after return");
        svc.submit(c.as(c.steward()), id);
        svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:ok", null);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.activate(c.as(c.steward()), id));
        assertEquals(2, denials(c.tenant(), "SELF_APPROVAL"));
        assertThrows(Exception.class, () -> adminSql("update loc_label set label_text='x' where tenant_id=?", c.tenant()), "evidence tables refuse updates");
        assertEquals(0, adminCount("select count(*) from loc_release_event where tenant_id=? and state='ACTIVE'", c.tenant()), "every refusal records nothing");
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // CORE-24-T03
        Ctx a = ctx(), b = ctx();
        UUID id = UUID.randomUUID();
        var d = svc.draft(a.as(a.steward()), id, "policy:a", "1", "calendar:a", null, null, null);
        assertEquals(d, svc.draft(a.as(a.steward()), id, "policy:a", "1", "calendar:a", null, null, null), "replay returns the stored release");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.draft(a.as(a.steward()), id, "policy:a", "1", "calendar:other", null, null, null), "same id, different content");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.draft(a.as(a.steward()), UUID.randomUUID(), "policy:a", "1", "calendar:a", null, null, null), "a version is never reused");
        var l = svc.addLabel(a.as(a.steward()), id, "k", "en-CM", "Text");
        assertEquals(l, svc.addLabel(a.as(a.steward()), id, "k", "en-CM", "Text"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.addLabel(a.as(a.steward()), id, "k", "en-CM", "Other"));
        svc.addLabel(a.as(a.steward()), id, "k", "fr-CM", "Texte");
        var s = svc.submit(a.as(a.steward()), id);
        assertEquals(s, svc.submit(a.as(a.steward()), id));
        var ap = svc.decide(a.as(a.reviewer()), id, "APPROVE", "approval:a", null);
        assertEquals(ap, svc.decide(a.as(a.reviewer()), id, "APPROVE", "approval:a", null));
        var act = svc.activate(a.as(a.reviewer()), id);
        assertEquals(act, svc.activate(a.as(a.reviewer()), id));
        assertEquals(1, adminCount("select count(*) from loc_release_event where tenant_id=? and state='ACTIVE'", a.tenant()));
        // Roles: an unrelated role is denied every operation; the reviewer cannot draft; the steward cannot decide.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.list(a.as(a.outsider()), null, null));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.report(a.as(a.outsider())));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.draft(a.as(a.reviewer()), UUID.randomUUID(), "policy:r", "1", "calendar:r", null, null, null));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.activate(a.as(a.steward()), id));
        // Tenant isolation.
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.steward()), id));
        assertTrue(svc.list(b.as(b.reviewer()), null, null).isEmpty());
        assertEquals(0, svc.report(b.as(b.reviewer())).releases());
    }
}
