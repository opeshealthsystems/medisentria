package com.opeshealth.medisentria.surveillance;

/**
 * The one outbound route from a One Health referral to a cross-sector authority (animal health, environment, agriculture, wildlife, water). It carries the referral
 * reference, signal type, area and evidence reference only: never a person. A returned status only says the authority endpoint accepted the referral; the authority's
 * own finding arrives later as feedback. No authority here is real until a signed inter-ministerial contract exists.
 */
public interface OneHealthAuthorityTransport {
    boolean supports(String authorityRef);
    int send(String authorityRef, String contractVersion, String authority, String referralId, String signalType, String sector, String areaCode, String observedOn, String evidenceRef);
}
