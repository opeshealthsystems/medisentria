package com.opeshealth.medisentria.exchange;

import org.springframework.stereotype.Component;

/** TEST infrastructure, not a real partner system. Destinations: mock:ok (202), mock:fail (500), mock:down (503). */
@Component
class MockExchangeTransport implements ExchangeTransport {
    @Override public boolean supports(String destination) { return destination.startsWith("mock:"); }
    @Override public int send(String destination, String purpose, String contractVersion, String payload, String payloadHash) { return switch (destination) { case "mock:ok" -> 202; case "mock:fail" -> 500; default -> 503; }; }
}
