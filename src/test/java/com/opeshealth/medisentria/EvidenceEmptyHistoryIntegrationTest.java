package com.opeshealth.medisentria;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** A surveillance episode with no recorded evidence has an empty history for its readers, is not-found for another organisation, and is refused without a surveillance grant whether or not the episode exists. Synthetic. */
class EvidenceEmptyHistoryIntegrationTest extends FoundationTestBase {
    @Autowired EvidenceService evidence;

    private UUID episode(UUID tenant) {
        UUID id = UUID.randomUUID();
        adminSql("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by) values (?,?,?,?,?,?,?)",
            tenant, id, "link:synthetic-" + id, "ICD-10-WHO", "2019", "A00", "fixture");
        return id;
    }

    @Test void emptyForAReaderButNotFoundForOtherTenantsAndPeopleWithoutTheGrant() {
        UUID tenant = UUID.randomUUID(), other = UUID.randomUUID();
        UUID id = episode(tenant);
        String reader = subject("dis"), outsider = subject("out"), nobody = subject("none");
        grant(tenant, reader, "district_officer", "disease_surveillance");
        grant(other, outsider, "district_officer", "disease_surveillance");
        assertEquals(List.of(), evidence.history(principal(tenant, reader), id));
        assertThrows(ApiErrors.Missing.class, () -> evidence.history(principal(other, outsider), id));
        assertThrows(FoundationExceptions.Denied.class, () -> evidence.history(principal(other, reader), id));
        assertThrows(FoundationExceptions.Denied.class, () -> evidence.history(principal(tenant, nobody), id));
        assertThrows(ApiErrors.Missing.class, () -> evidence.history(principal(tenant, reader), UUID.randomUUID()));
        assertThrows(FoundationExceptions.Denied.class, () -> evidence.history(principal(tenant, nobody), UUID.randomUUID()));
    }
}
