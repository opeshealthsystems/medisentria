package com.opeshealth.medisentria.civilregistration;

/**
 * The one outbound route to a designated civil registry. A returned status only says the registry endpoint accepted the notification for processing: it is never a registration. The registry's
 * own decision and registration reference arrive later, as an inbound receipt (CivilRegistrationService.receive). No registry here is real until a signed national contract exists.
 */
public interface CivilRegistryTransport {
    boolean supports(String recipientRef);
    int submit(String recipientRef, String contractVersion, String noticeRef, String eventType, String eventDate, String personLink, String evidenceRef);
}
