package com.opeshealth.medisentria.notifications;

import org.springframework.stereotype.Component;

/** TEST infrastructure, not a real SMS, email or push gateway: no real person is contacted. Addresses: mock:ok (202), mock:fail (500), mock:down (503). */
@Component
class MockNotificationTransport implements NotificationTransport {
    @Override public boolean supports(String address) { return address.startsWith("mock:"); }
    @Override public int send(String channel, String address, String body) {
        return switch (address) { case "mock:ok" -> 202; case "mock:fail" -> 500; default -> 503; };
    }
}
