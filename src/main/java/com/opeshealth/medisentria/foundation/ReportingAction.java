package com.opeshealth.medisentria.foundation;

/**
 * The complete catalogue of legal disease-reporting actions a suspended organisation can be allowed to keep. Deployment configuration picks from this list; it cannot add to it.
 * Each entry is one HTTP route (UUID path segments only) and the matching {@link Gate} action under the {@code disease_surveillance} purpose. Nothing else is ever exempt:
 * no lists, reports, exports, policy changes, retraction, escalation, offline synchronisation or general notifications.
 */
public enum ReportingAction {
    /** Report (ingest) a case signal: the report itself. */
    REPORT_CASE("POST", "/api/v1/surveillance/signals", "SIGNAL_INGEST"),
    /** A person's classification: a statutory notification cannot be prepared for an unclassified signal. */
    CLASSIFY_CASE("POST", "/api/v1/surveillance/signals/{id}/classification", "SIGNAL_CLASSIFY"),
    /** Read one signal by id, so the second officer can see what they are classifying. */
    READ_CASE("GET", "/api/v1/surveillance/signals/{id}", "SIGNAL_READ"),
    /** Create the statutory notification: the step before sending it. */
    PREPARE_NOTIFICATION("POST", "/api/v1/surveillance/notifications", "NOTIFICATION_PREPARE"),
    /** Send the statutory notification. */
    SEND_NOTIFICATION("POST", "/api/v1/surveillance/notifications/{id}/dispatch", "NOTIFICATION_SEND"),
    /** Record the receipt: a notification is not successful without it. */
    RECORD_NOTIFICATION_RECEIPT("POST", "/api/v1/surveillance/notifications/{id}/receipt", "NOTIFICATION_ACKNOWLEDGE"),
    /** Read one notification by id, to check it was sent and is acknowledged. */
    READ_NOTIFICATION("GET", "/api/v1/surveillance/notifications/{id}", "NOTIFICATION_READ");

    static final String PURPOSE = "disease_surveillance";
    private final String method, route, gateAction;
    private final java.util.regex.Pattern path;

    ReportingAction(String method, String route, String gateAction) {
        this.method = method; this.route = route; this.gateAction = gateAction;
        this.path = java.util.regex.Pattern.compile(route.replace("{id}", "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"));
    }
    public String method() { return method; }
    public String route() { return route; }
    String gateAction() { return gateAction; }
    boolean matches(String requestMethod, String requestPath) { return method.equals(requestMethod) && path.matcher(requestPath).matches(); }
}
