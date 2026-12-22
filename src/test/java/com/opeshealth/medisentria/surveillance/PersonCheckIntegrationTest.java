package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.surveillance.PersonCheckService.PersonCheck;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-05-T01: a case's person reference against the patient register. Synthetic data only. */
class PersonCheckIntegrationTest extends FoundationTestBase {
    @Autowired PersonCheckService svc;

    private UUID person(UUID t, String ref, UUID link) {
        UUID r = UUID.randomUUID();
        adminSql("insert into mpi_record(tenant_id,record_id,source_namespace,source_patient_ref,identifier_issuer,identifier_value,family_name,given_name,birth_date,gender,family_key,fingerprint,registered_by) values (?,?,?,?,'SYN',?,'Syn','Person','1990-01-01','unknown','SN',?,'fixture')", t, r, "clinic-" + r.toString().substring(0, 4), ref, r.toString(), r.toString());
        adminSql("insert into mpi_membership(tenant_id,record_id,link_id,actor) values (?,?,?,'fixture')", t, r, link);
        return r;
    }
    private UUID signal(UUID t, UUID facility, String person, String condition) {
        UUID s = UUID.randomUUID();
        adminSql("insert into case_signal(tenant_id,signal_id,facility_id,evidence_ref,source_version,patient_link,code_system,code_version,condition_code,event_time,ingested_by) values (?,?,?,?,'1',?,'ICD-10-WHO','2019',?,now()-interval '1 day','fixture')", t, s, facility, "ev-" + s, person, condition);
        adminSql("insert into case_signal_event(tenant_id,signal_id,state,actor) values (?,?,'CANDIDATE','fixture')", t, s);
        return s;
    }

    @Test void onePersonWrittenTwoWaysIsPointedOutAndUnknownPeopleAreVisible() {
        UUID t = UUID.randomUUID(), f1 = UUID.randomUUID(), f2 = UUID.randomUUID(), link = UUID.randomUUID();
        String officer = subject("off"), local = subject("loc"), none = subject("non");
        grant(t, officer, "surveillance_officer", "disease_surveillance"); grant(t, local, "surveillance_officer", "disease_surveillance", "facility:" + f1);
        UUID a = person(t, "card-1", link), b = person(t, "card-2", link); person(t, "card-9", UUID.randomUUID()); person(t, "card-9", UUID.randomUUID());
        UUID one = signal(t, f1, "card-1", "A00"), two = signal(t, f2, "patient:" + b, "A00"), malaria = signal(t, f1, "mpi:" + link, "B50"), stranger = signal(t, f1, "card-77", "A00"), unclear = signal(t, f1, "card-9", "A00");
        PersonCheck c = svc.check(principal(t, officer), one);
        assertEquals("REGISTERED", c.status()); assertTrue(c.sameEpisodeAdvised());
        assertEquals(Set.of(two, malaria), new HashSet<>(c.writtenDifferently().stream().map(PersonCheckService.RelatedCase::signalId).toList()));
        PersonCheck scoped = svc.check(principal(t, local), one);
        assertEquals(List.of(malaria), scoped.writtenDifferently().stream().map(PersonCheckService.RelatedCase::signalId).toList(), "a case of another facility is not revealed"); assertFalse(scoped.sameEpisodeAdvised());
        assertEquals("REGISTERED", svc.check(principal(t, officer), signal(t, f1, a.toString(), "J09")).status());
        assertEquals("NOT_REGISTERED", svc.check(principal(t, officer), stranger).status()); assertEquals("AMBIGUOUS", svc.check(principal(t, officer), unclear).status());
        assertThrows(FoundationExceptions.Missing.class, () -> svc.check(principal(t, local), two)); assertThrows(FoundationExceptions.Denied.class, () -> svc.check(principal(t, none), one));
        // Same links in both cases' episode: nothing left to check.
        UUID ep = UUID.randomUUID();
        adminSql("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by) values (?,?,'card-1','ICD-10-WHO','2019','A00','fixture')", t, ep);
        for (UUID s : List.of(one, two)) adminSql("insert into episode_signal_link(tenant_id,episode_id,signal_id,action,actor) values (?,?,?,'LINKED','fixture')", t, ep, s);
        assertFalse(svc.check(principal(t, officer), one).sameEpisodeAdvised());
        UUID other = UUID.randomUUID(); grant(other, officer, "surveillance_officer", "disease_surveillance");
        assertEquals("NOT_REGISTERED", svc.check(principal(other, officer), signal(other, f1, "card-1", "A00")).status(), "another organisation's register is not consulted");
    }
}
