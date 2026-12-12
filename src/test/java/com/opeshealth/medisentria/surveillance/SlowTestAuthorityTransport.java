package com.opeshealth.medisentria.surveillance;

import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Component;

/** TEST ONLY: a synthetic authority that answers slowly (202 after 400 ms), so concurrent dispatches overlap. Counts the sends it receives. */
@Component
class SlowTestAuthorityTransport implements OneHealthAuthorityTransport {
    static final AtomicInteger SENT = new AtomicInteger();
    @Override public boolean supports(String authorityRef) { return authorityRef.startsWith("slowtest:"); }
    @Override public int send(String authorityRef, String contractVersion, String authority, String referralId, String signalType, String sector, String areaCode, String observedOn, String evidenceRef) {
        SENT.incrementAndGet();
        try { Thread.sleep(400); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        return 202;
    }
}
