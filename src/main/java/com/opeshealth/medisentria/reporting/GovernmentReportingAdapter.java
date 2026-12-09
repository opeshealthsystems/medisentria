package com.opeshealth.medisentria.reporting;

import java.util.Map;

/** The one outbound route for government reports. Implementations must report the receiver's own import summary; an HTTP status alone is not acceptance. */
public interface GovernmentReportingAdapter {
    record Submission(String recipientRef, String period, String orgUnitRef, int reportVersion, Map<String, Long> valuesByElement) {}
    record Response(int httpStatus, String receiptRef, Integer imported, Integer ignored, Integer conflicts) {}
    boolean supports(String recipientRef);
    Response submit(Submission submission);
}
