package com.opeshealth.medisentria.reporting;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The one outbound route for government reports. Implementations must report the receiver's own import summary; an HTTP status alone is not acceptance. Never called inside a database transaction. */
public interface GovernmentReportingAdapter {
    /** externalOrgUnit is the receiver's own code when a map is in force, otherwise null. label is null for a full report; otherwise it says what is left out and must travel with the figures. */
    record Submission(String recipientRef, String period, String orgUnitRef, String externalOrgUnit, int reportVersion, Map<String, Long> valuesByElement, String idempotencyKey, String label) {}
    /** SENT: the receiver answered with an import summary. REFUSED: nothing was stored. UNKNOWN: the figures may or may not have been stored; only reconciliation can tell. */
    enum Outcome { SENT, REFUSED, UNKNOWN }
    record Response(int httpStatus, String receiptRef, Integer imported, Integer updated, Integer ignored, Integer conflicts, Outcome outcome, List<String> notes) {}
    enum Match { SAME, NONE, DIFFERENT, UNAVAILABLE }
    /** What the receiver holds now, compared with what was sent. */
    record ReadBack(Match match, List<String> notes) {}

    boolean supports(String recipientRef);
    Response submit(Submission submission);
    /** The recipients offered to this organisation. */
    List<String> recipients(UUID tenant);
    /** A test receiver contacts nobody. */
    boolean test();
    default boolean availableTo(UUID tenant, String recipientRef) { return supports(recipientRef) && recipients(tenant).contains(recipientRef); }
    default boolean validElement(String elementRef) { return true; }
    default boolean validOrgUnit(String externalOrgUnit) { return true; }
    /** True when a report can only name an organisation unit through an approved map. */
    default boolean requiresOrgUnitMap() { return false; }
    /** Null when the receiver cannot be asked what it holds; the import summary is then the only evidence. */
    default ReadBack readBack(Submission submission) { return null; }
}
