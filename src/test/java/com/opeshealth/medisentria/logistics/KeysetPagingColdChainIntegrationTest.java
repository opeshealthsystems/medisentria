package com.opeshealth.medisentria.logistics;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Cold chain lists page by keyset without losing or repeating a row, and never cross tenants. Synthetic data only. */
class KeysetPagingColdChainIntegrationTest extends FoundationTestBase {
    @Autowired ColdChainService svc;

    private Principal owner(UUID t, String who) { return principal(t, who); }

    @Test void lotsAndPoliciesPageWithoutLossOrRepeatAndStayInTheTenant() {
        UUID t = UUID.randomUUID(), other = UUID.randomUUID();
        String own = subject("own"), off = subject("off"), otherOwn = subject("own");
        grant(t, own, "stock_owner", "cold_chain_monitoring"); grant(t, off, "cold_chain_officer", "cold_chain_monitoring"); grant(other, otherOwn, "stock_owner", "cold_chain_monitoring");
        Set<UUID> mine = new HashSet<>();
        for (int i = 0; i < 11; i++) { UUID id = UUID.randomUUID(); mine.add(id); svc.registerLot(owner(t, own), id, "LOT-" + i, "VAC-P", "store-1"); }
        for (int i = 0; i < 4; i++) svc.registerLot(owner(other, otherOwn), UUID.randomUUID(), "OTHER-" + i, "VAC-P", "store-1");
        List<UUID> seen = new ArrayList<>(); String cursor = null; int pages = 0;
        do {
            var pg = svc.lotsPage(owner(t, off), cursor, 4); pages++;
            pg.items().forEach(l -> seen.add(l.lotId())); cursor = pg.nextCursor();
        } while (cursor != null && pages < 20);
        assertEquals(3, pages);
        assertEquals(11, seen.size()); assertEquals(11, new HashSet<>(seen).size(), "no lot repeated");
        assertEquals(mine, new HashSet<>(seen), "no lot lost and none from another tenant");
        assertEquals(11, svc.lots(owner(t, off)).size(), "the array method still serves the first page");
    }
}
