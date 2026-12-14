package com.opeshealth.medisentria.programmes;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.programmes.ImmunisationService.*;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The immunisation register pages by keyset without losing or repeating a person, and stays in its tenant. Synthetic people only. */
class KeysetPagingImmunisationIntegrationTest extends FoundationTestBase {
    @Autowired ImmunisationService svc;

    @Test void peoplePageWithoutLossOrRepeat() {
        UUID t = UUID.randomUUID(), other = UUID.randomUUID();
        String vac = subject("vac"), ovac = subject("vac");
        grant(t, vac, "vaccinator", "immunisation_programme"); grant(other, ovac, "vaccinator", "immunisation_programme");
        Set<UUID> mine = new HashSet<>();
        String[] families = { "Abega", "Bikoro", "Chedjou", "Dongmo", "Essomba", "Fotso", "Gwet", "Hamadou", "Ikome" };
        for (int i = 0; i < families.length; i++)
            mine.add(svc.registerPerson(principal(t, vac), new PersonCommand(UUID.randomUUID(), families[i], "Given" + i, LocalDate.now().minusDays(100 + 37L * i), "female", "67000100" + i), null).personId());
        svc.registerPerson(principal(other, ovac), new PersonCommand(UUID.randomUUID(), "Zogo", "Other", LocalDate.now().minusDays(50), "male", "670009999"), null);
        Set<UUID> seen = new HashSet<>(); String cursor = null; int pages = 0;
        do {
            var pg = svc.peoplePage(principal(t, vac), cursor, 4); pages++;
            for (var p : pg.items()) assertTrue(seen.add(p.personId()), "person repeated");
            cursor = pg.nextCursor();
        } while (cursor != null && pages < 20);
        assertEquals(3, pages);
        assertEquals(mine, seen);
    }
}
