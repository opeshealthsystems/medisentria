package com.opeshealth.medisentria.printing;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.DatabaseScope;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.access.Capabilities;
import com.opeshealth.medisentria.printing.PrintedDocumentService.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.support.TransactionTemplate;

/** Register of printed documents: permission, tenant isolation, append-only, and a public answer that reveals nothing else. Invented data. */
class PrintedDocumentIntegrationTest extends FoundationTestBase {
    @Autowired PrintedDocumentService svc;
    @Autowired TransactionTemplate tx;

    private static final String HASH = "7f3a91c2".repeat(8);
    private Principal officer(UUID t) { String s = subject("officer"); grant(t, s, "surveillance_officer", "disease_surveillance"); return principal(t, s, false); }
    private static RegisterCommand cmd(UUID id, String kind, String capability, String place, String output) { return new RegisterCommand(id, kind, capability, "2026-01-01/2026-06-30", place, "en", HASH, output); }
    private static RegisterCommand cmd(String output) { return cmd(UUID.randomUUID(), "WEEKLY_BULLETIN", "surveillance.overview.report.read", "Littoral", output); }

    @Test void aDocumentGetsOneNumberAndEveryOutputIsRecorded() {
        UUID t = UUID.randomUUID(); Principal p = officer(t); RegisterCommand c = cmd("PRINT");
        DocumentView a = svc.register(p, c);
        assertTrue(a.number().matches("DOC-[2-9A-HJ-NP-Z]{4}-[2-9A-HJ-NP-Z]{4}")); assertEquals("7F3A-91C2", a.checkCode()); assertEquals("Littoral", a.place());
        DocumentView b = svc.register(p, new RegisterCommand(c.documentId(), c.kind(), c.capability(), c.period(), c.place(), "en", HASH, "PDF"));
        assertEquals(a.number(), b.number()); assertEquals(Set.of("PRINT", "PDF"), Set.copyOf(b.outputs()));
        assertEquals(2, adminCount("select count(*) from audit_event where tenant_id=? and action='DOCUMENT_OUTPUT' and decision='ALLOW' and resource_ref=?", t, a.number()));
        assertEquals(List.of(a.number()), svc.mine(p, null, null).items().stream().map(DocumentView::number).toList());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.register(p, new RegisterCommand(c.documentId(), c.kind(), c.capability(), c.period(), c.place(), "en", "0".repeat(64), "PDF")), "other content never gets a number that is already used");
    }

    @Test void withoutThePermissionNothingIsRegistered() {
        UUID t = UUID.randomUUID(); Principal nobody = principal(t, subject("nobody"), false), p = officer(t);
        assertThrows(FoundationExceptions.Denied.class, () -> svc.register(nobody, cmd("PRINT")));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.register(p, cmd(UUID.randomUUID(), "AUDIT_EXTRACT", "audit-trail.read", null, "PDF")));
        assertEquals(0, adminCount("select count(*) from printed_document where tenant_id=?", t));
        assertEquals(2, denials(t, "NO_ACTIVE_GRANT"));
        // A kind cannot be claimed under a permission that opens something else, and a permission that is not for reading is not accepted.
        assertThrows(IllegalArgumentException.class, () -> svc.register(p, cmd(UUID.randomUUID(), "AUDIT_EXTRACT", "surveillance.overview.report.read", null, "PDF")));
        assertThrows(IllegalArgumentException.class, () -> svc.register(p, cmd(UUID.randomUUID(), "LIST", "surveillance.cases.ingest", null, "PDF")));
        assertThrows(IllegalArgumentException.class, () -> svc.register(p, cmd(UUID.randomUUID(), "SECRET", "surveillance.cases.read", null, "PDF")));
    }

    @Test void documentsAboutPeopleKeepNoPlace() {
        UUID t = UUID.randomUUID(); Principal p = officer(t);
        assertNull(svc.register(p, cmd(UUID.randomUUID(), "CASE_NOTIFICATION", "surveillance.cases.read", "Amina Exemple", "PRINT")).place());
        assertEquals(0, adminCount("select count(*) from printed_document where tenant_id=? and place is not null", t));
    }

    @Test void theRegisterIsAppendOnlyAndEachOrganisationSeesItsOwn() {
        UUID t = UUID.randomUUID(), other = UUID.randomUUID(); Principal p = officer(t), q = officer(other); DocumentView a = svc.register(p, cmd("PDF"));
        assertTrue(svc.mine(q, null, null).items().isEmpty());
        assertThrows(FoundationExceptions.Missing.class, () -> svc.withdraw(q, a.documentId()));
        assertEquals(0, tx.<Integer>execute(s -> { DatabaseScope.bind(db, q.scope()); return db.queryForObject("select count(*) from printed_document where number=?", Integer.class, a.number()); }));
        assertThrows(DataAccessException.class, () -> tx.execute(s -> { DatabaseScope.bind(db, p.scope()); return db.update("update printed_document set kind='LIST' where number=?", a.number()); }));
        assertThrows(DataAccessException.class, () -> tx.execute(s -> { DatabaseScope.bind(db, p.scope()); return db.update("delete from printed_document_event where number=?", a.number()); }));
        assertThrows(IllegalStateException.class, () -> adminSql("update printed_document set kind='LIST' where number=?", a.number()));
        assertThrows(IllegalStateException.class, () -> adminSql("delete from printed_document_event where number=?", a.number()));
        assertThrows(DataAccessException.class, () -> tx.execute(s -> { DatabaseScope.bind(db, q.scope()); return db.update("insert into printed_document(tenant_id,document_id,number,kind,capability,language,content_hash,issued_by) values (?,?,'DOC-2222-2222','LIST','x','en',?,'x')", t, UUID.randomUUID(), HASH); }));
    }

    @Test void thePublicAnswerSaysOnlyWhetherTheNumberIsGenuine() {
        UUID t = UUID.randomUUID(); Principal p = officer(t); DocumentView a = svc.register(p, cmd("PRINT"));
        PublicAnswer yes = svc.status(a.number().toLowerCase(Locale.ROOT));
        assertEquals("GENUINE", yes.state()); assertEquals("WEEKLY_BULLETIN", yes.kind()); assertEquals("7F3A-91C2", yes.checkCode());
        assertEquals(List.of("state", "kind", "issuedAt", "organisation", "checkCode"), Arrays.stream(PublicAnswer.class.getRecordComponents()).map(java.lang.reflect.RecordComponent::getName).toList(), "no person, no place, no period, no fingerprint");
        assertEquals(new PublicAnswer("UNKNOWN", null, null, null, null), svc.status("DOC-ZZZZ-ZZZZ"));
        for (String bad : new String[] { null, "", "DOC-%", "' or 1=1 --", "DOC-0000-0000" }) assertEquals(svc.status("DOC-ZZZZ-ZZZZ"), svc.status(bad), "a malformed number gets the answer of an unused one");
        // The public setting opens one row, never the table.
        assertEquals(1, tx.<Integer>execute(s -> { db.queryForObject("select set_config('medisentria.document_number',?,true)", String.class, a.number()); return db.queryForObject("select count(*) from printed_document", Integer.class); }));
        assertEquals(0, tx.<Integer>execute(s -> db.queryForObject("select count(*) from printed_document", Integer.class)));
    }

    @Test void onlyTheIssuerWithdrawsAndAWithdrawnDocumentStaysWithdrawn() {
        UUID t = UUID.randomUUID(); Principal p = officer(t), colleague = officer(t); RegisterCommand c = cmd("PRINT"); DocumentView a = svc.register(p, c);
        assertThrows(FoundationExceptions.Missing.class, () -> svc.withdraw(colleague, a.documentId()));
        assertNotNull(svc.withdraw(p, a.documentId()).withdrawnAt()); assertNotNull(svc.withdraw(p, a.documentId()).withdrawnAt());
        assertEquals("WITHDRAWN", svc.status(a.number()).state());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.register(p, c));
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='DOCUMENT_WITHDRAW'", t));
    }

    @Test void facilityNamesAreThoseOfTheOwnOrganisation() {
        UUID t = UUID.randomUUID(), f = UUID.randomUUID(); Principal p = officer(t), q = officer(UUID.randomUUID());
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,'INVENTED-1','authority:syn','SYNTHETIC','lic:syn',current_date+30,'SYN','rep:syn','fixture')", t, f);
        assertEquals("INVENTED-1", svc.facilityNames(p, List.of(f)).get(f));
        assertTrue(svc.facilityNames(q, List.of(f)).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> svc.facilityNames(p, java.util.stream.Stream.generate(UUID::randomUUID).limit(501).toList()));
    }

    @Test void everyKindNamesARealPermission() {
        PrintedDocumentService.KINDS.forEach((kind, caps) -> caps.forEach(c -> { assertTrue(Capabilities.ALL.containsKey(c), kind + " " + c); assertTrue(c.endsWith(".read")); }));
    }
}
