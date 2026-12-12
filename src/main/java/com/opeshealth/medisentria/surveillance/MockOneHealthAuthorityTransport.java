package com.opeshealth.medisentria.surveillance;

import org.springframework.stereotype.Component;

/** TEST infrastructure, not a real authority: nothing leaves the system. Authorities: mock:authority (202), mock:fail (500), mock:down (503). */
@Component
class MockOneHealthAuthorityTransport implements OneHealthAuthorityTransport {
    @Override public boolean supports(String authorityRef) { return authorityRef.startsWith("mock:"); }
    @Override public int send(String authorityRef, String contractVersion, String authority, String referralId, String signalType, String sector, String areaCode, String observedOn, String evidenceRef) {
        return switch (authorityRef) { case "mock:authority" -> 202; case "mock:fail" -> 500; default -> 503; };
    }
}
