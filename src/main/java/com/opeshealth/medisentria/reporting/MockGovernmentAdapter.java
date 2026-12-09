package com.opeshealth.medisentria.reporting;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.springframework.stereotype.Component;

/**
 * TEST INFRASTRUCTURE, NOT DHIS2. A deterministic stand-in so the full send-and-reconcile workflow can be proven. Real DHIS2 (or national
 * system) conformance is an open release gate and needs a real adapter, credentials and an agreed contract. Behaviour is chosen by the recipient:
 * mock:accept (imports every element), mock:partial (HTTP 200 but ignores one element), mock:conflict (HTTP 200 with one conflict),
 * mock:down (HTTP 503, nothing imported). It never contacts a network and never receives real data.
 */
@Component
public class MockGovernmentAdapter implements GovernmentReportingAdapter {
    @Override public boolean supports(String recipientRef) { return recipientRef != null && recipientRef.matches("mock:(accept|partial|conflict|down)"); }

    @Override public Response submit(Submission s) {
        int n = s.valuesByElement().size();
        String receipt = "MOCK-" + digest(s.recipientRef() + s.period() + s.orgUnitRef() + s.reportVersion() + s.valuesByElement()).substring(0, 12);
        return switch (s.recipientRef()) {
            case "mock:accept" -> new Response(200, receipt, n, 0, 0);
            case "mock:partial" -> new Response(200, receipt, Math.max(0, n - 1), Math.min(1, n), 0);
            case "mock:conflict" -> new Response(200, receipt, Math.max(0, n - 1), 0, Math.min(1, n));
            case "mock:down" -> new Response(503, null, null, null, null);
            default -> throw new IllegalArgumentException("Unsupported recipient");
        };
    }
    private static String digest(String s) { try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); } catch (Exception e) { throw new IllegalStateException(e); } }
}
