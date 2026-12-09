package com.opeshealth.medisentria.notifications;

/** The one outbound route for messages. An HTTP-style status is only "accepted for delivery"; it never means the person saw the message. */
public interface NotificationTransport {
    boolean supports(String address);
    int send(String channel, String address, String body);
}
