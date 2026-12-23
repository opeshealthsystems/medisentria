package com.opeshealth.medisentria.surveillance;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** app.notify.mode = disabled (default) | https. Addresses and credentials come from the environment, never from the repository. */
@Configuration
class NotificationSenderConfiguration {
    @Bean NotificationSender notificationSender(NotificationDeliverySettings settings, @Value("${app.notify.mode:disabled}") String mode, @Value("${app.notify.url:}") String url,
            @Value("${app.notify.bearer:}") String bearer, @Value("${app.notify.bearer-file:}") String bearerFile, @Value("${app.notify.client-certificate-file:}") String certificate,
            @Value("${app.notify.client-certificate-password-file:}") String certificatePassword, @Value("${app.notify.trusted-authority-file:}") String trusted,
            @Value("${app.notify.allow-private-network:false}") boolean allowPrivate, @Value("${app.notify.allow-loopback-http:false}") boolean loopback) {
        return switch (mode) {
            case "disabled" -> new NotificationSender.Disabled();
            case "https" -> new HttpsNotificationSender(url, settings.organisations(), new HttpsNotificationSender.Credentials(bearer, bearerFile, certificate, certificatePassword, trusted), settings.timeout(), allowPrivate, loopback);
            default -> throw new IllegalStateException("MEDISENTRIA_NOTIFY_MODE must be disabled or https");
        };
    }

    /** The background sender runs only where sending is configured. */
    @Configuration @EnableScheduling @ConditionalOnProperty(name = "app.notify.mode", havingValue = "https")
    static class Background {}
}
