package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.exports.DataExportService;
import com.opeshealth.medisentria.foundation.exports.DataExportService.Command;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Row-level exports of the account, access, area and code registers need a second person before the file leaves. Synthetic data only. */
class DataExportIntegrationTest extends FoundationTestBase {
    @Autowired DataExportService exports;

    private static Command access(UUID id, String recipient) { return new Command(id, "TEAM_ACCESS", recipient, null, null, null, null); }

    @Test void aSecondPersonReleasesTheFrozenFileToANamedRecipient() {
        UUID t = UUID.randomUUID(), id = UUID.randomUUID();
        String asker = subject("asker"), approver = subject("approver"), admin = subject("tenantadmin");
        grant(t, asker, "privacy_officer", "foundation_administration"); grant(t, approver, "security_admin", "foundation_administration"); grant(t, admin, "tenant_admin", "foundation_administration");
        assertThrows(IllegalArgumentException.class, () -> exports.request(principal(t, asker), access(id, null)), "the recipient must be named");
        assertThrows(IllegalArgumentException.class, () -> exports.request(principal(t, asker), new Command(id, "TEAM_ACCESS", "regulator:1", null, null, java.time.LocalDate.of(2026, 1, 1), null)), "a choice this register does not have is refused, not ignored");
        assertThrows(FoundationExceptions.Denied.class, () -> exports.request(principal(t, asker, false), access(id, "regulator:1")), "step-up");
        assertThrows(FoundationExceptions.Denied.class, () -> exports.request(principal(t, admin), access(id, "regulator:1")), "no export permission");
        var v = exports.request(principal(t, asker), access(id, "regulator:1"));
        assertEquals("REQUESTED", v.state()); assertEquals(3, v.rowCount()); assertTrue(v.mine());
        assertEquals(v, exports.request(principal(t, asker), access(id, "regulator:1")), "same request again changes nothing");
        assertThrows(FoundationExceptions.Conflict.class, () -> exports.request(principal(t, asker), access(id, "regulator:2")));
        assertThrows(FoundationExceptions.Rejected.class, () -> exports.download(principal(t, asker), id), "not before approval");
        assertThrows(FoundationExceptions.Rejected.class, () -> exports.decide(principal(t, asker), id, "APPROVE", "approval:1"), "never one's own");
        assertEquals(1, denials(t, "SELF_APPROVAL")); assertEquals(1, denials(t, "DATA_EXPORT_NOT_APPROVED"));
        assertThrows(FoundationExceptions.Denied.class, () -> exports.decide(principal(t, approver, false), id, "APPROVE", "approval:1"), "step-up");
        grant(t, subject("later"), "auditor", "audit_review"); // after the request: not in the frozen file
        assertEquals("APPROVED", exports.decide(principal(t, approver), id, "APPROVE", "approval:1").state());
        assertEquals("APPROVED", exports.decide(principal(t, approver), id, "APPROVE", "approval:1").state(), "replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> exports.decide(principal(t, approver), id, "REJECT", "approval:2"));
        var file = exports.download(principal(t, asker), id);
        assertEquals("team-access-register.csv", file.name());
        assertTrue(file.content().startsWith("# report: team-access-register\n# recipient: regulator:1\n"), file.content());
        for (String part : new String[] { "# scope: Whole organisation", "# definitionVersion: Not applicable", "# dataAsOf: ", "# period: All dates" }) assertTrue(file.content().contains(part), part);
        assertTrue(file.content().contains(asker)); assertFalse(file.content().contains("later-"));
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='REPORT_EXPORT_RECIPIENT' and resource_ref='regulator:1' and reason_code='TEAM-ACCESS-REGISTER'", t));
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='DATA_EXPORT_DOWNLOAD' and decision='ALLOW' and resource_ref=?", t, id.toString()));
        assertThrows(IllegalStateException.class, () -> adminSql("update data_export set content='x' where export_id=?", id), "append-only");
    }

    @Test void refusedFilesOtherRegistersAndOtherOrganisationsStayClosed() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), id = UUID.randomUUID();
        String asker = subject("asker"), approver = subject("approver"), steward = subject("steward"), reviewer = subject("reviewer"), foreign = subject("foreign");
        grant(a, asker, "auditor", "audit_review"); grant(a, approver, "security_admin", "foundation_administration");
        grant(a, steward, "registry_steward", "registry_management"); grant(a, reviewer, "government_reviewer", "registry_management");
        grant(b, foreign, "security_admin", "foundation_administration");
        exports.request(principal(a, asker), new Command(id, "ACCOUNT_SECURITY", "regulator:1", "2026-01-01", "2026-12-31", null, null));
        assertThrows(FoundationExceptions.Denied.class, () -> exports.decide(principal(a, reviewer), id, "APPROVE", "approval:1"), "a reviewer of areas does not release account events");
        assertThrows(FoundationExceptions.Missing.class, () -> exports.decide(principal(b, foreign), id, "APPROVE", "approval:1"), "another organisation's export does not exist here");
        assertThrows(FoundationExceptions.Denied.class, () -> exports.download(principal(a, subject("nobody")), UUID.randomUUID()));
        exports.decide(principal(a, approver), id, "REJECT", "approval:1");
        assertThrows(FoundationExceptions.Rejected.class, () -> exports.download(principal(a, asker), id), "a refused file never leaves");
        assertEquals(1, exports.page(principal(a, asker), "ACCOUNT_SECURITY", null, null).items().size());
        assertThrows(FoundationExceptions.Denied.class, () -> exports.page(principal(a, steward), "ACCOUNT_SECURITY", null, null));
        assertTrue(exports.page(principal(b, foreign), "ACCOUNT_SECURITY", null, null).items().isEmpty());

        UUID areas = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> exports.request(principal(a, steward), new Command(areas, "ADMINISTRATIVE_AREAS", "ministry", null, null, null, null)), "a date is needed");
        assertEquals(0, exports.request(principal(a, steward), new Command(areas, "ADMINISTRATIVE_AREAS", "ministry", null, null, LocalDate.of(2026, 6, 1), null)).rowCount());
        exports.decide(principal(a, reviewer), areas, "APPROVE", "approval:2");
        String file = exports.download(principal(a, steward), areas).content();
        assertTrue(file.contains("# period.asOf: 2026-06-01") && file.contains("# definitionVersion: No approved rule in force"), file);
    }
}
