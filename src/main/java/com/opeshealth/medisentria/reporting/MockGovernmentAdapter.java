package com.opeshealth.medisentria.reporting;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * TEST INFRASTRUCTURE, NOT DHIS2. A deterministic stand-in so the full send-and-reconcile workflow can be proven. The real
 * connection is Dhis2GovernmentAdapter; its conformance with a real national system is an open release gate. Behaviour is chosen by the recipient:
 * mock:accept (imports every element), mock:partial (HTTP 200 but ignores one element), mock:conflict (HTTP 200 with one conflict),
 * mock:down (HTTP 503, nothing imported). It never contacts a network and never receives real data.
 */
@Component
public class MockGovernmentAdapter implements GovernmentReportingAdapter {
    @Override public boolean supports(String recipientRef) { return recipientRef != null && recipientRef.matches("mock:(accept|partial|conflict|down)"); }

    @Override public boolean test() { return true; }
    @Override public List<String> recipients(java.util.UUID tenant) { return List.of("mock:accept", "mock:partial", "mock:conflict", "mock:down"); }

    @Override public Response submit(Submission s) {
        int n = s.valuesByElement().size();
        String receipt = "MOCK-" + digest(s.recipientRef() + s.period() + s.orgUnitRef() + s.reportVersion() + s.valuesByElement()).substring(0, 12);
        return switch (s.recipientRef()) {
            case "mock:accept" -> new Response(200, receipt, n, 0, 0, 0, Outcome.SENT, List.of());
            case "mock:partial" -> new Response(200, receipt, Math.max(0, n - 1), 0, Math.min(1, n), 0, Outcome.SENT, List.of());
            case "mock:conflict" -> new Response(200, receipt, Math.max(0, n - 1), 0, 0, Math.min(1, n), Outcome.SENT, List.of());
            case "mock:down" -> new Response(503, null, null, null, null, null, Outcome.REFUSED, List.of());
            default -> throw new IllegalArgumentException("Unsupported recipient");
        };
    }
    private static String digest(String s) { try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); } catch (Exception e) { throw new IllegalStateException(e); } }
}
