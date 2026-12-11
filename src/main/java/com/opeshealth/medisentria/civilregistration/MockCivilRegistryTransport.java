package com.opeshealth.medisentria.civilregistration;

import org.springframework.stereotype.Component;

/** TEST infrastructure, not a real civil registry: nothing is registered and no real person is notified. Recipients: mock:registry (202), mock:fail (500), mock:down (503). */
@Component
class MockCivilRegistryTransport implements CivilRegistryTransport {
    @Override public boolean supports(String recipientRef) { return recipientRef.startsWith("mock:"); }
    @Override public int submit(String recipientRef, String contractVersion, String noticeRef, String eventType, String eventDate, String personLink, String evidenceRef) {
        return switch (recipientRef) { case "mock:registry" -> 202; case "mock:fail" -> 500; default -> 503; };
    }
}
