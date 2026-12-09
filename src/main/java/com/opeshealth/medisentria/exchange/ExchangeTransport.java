package com.opeshealth.medisentria.exchange;

/** The one outbound route. The returned status only says the destination accepted the transfer; it is never a clinical or financial decision. */
public interface ExchangeTransport {
    boolean supports(String destination);
    int send(String destination, String purpose, String contractVersion, String payload, String payloadHash);
}
