package com.opeshealth.medisentria.foundation.ohn;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** app.ohn.mode = disabled (default) | mock | secured-api. Credentials come from the environment, never from the repository. */
@Configuration
class OhnConfiguration {
    @Bean OhnEvidencePort ohnEvidencePort(@Value("${app.ohn.mode:disabled}") String mode, @Value("${app.ohn.base-url:}") String baseUrl,
            @Value("${app.ohn.bearer-token:}") String token, @Value("${app.ohn.allow-loopback-http:false}") boolean loopback) {
        return switch (mode) {
            case "mock" -> new MockOhnAdapter();
            case "secured-api" -> new SecuredOhnAdapter(baseUrl, token, loopback);
            case "disabled" -> new DisabledOhnAdapter();
            default -> throw new IllegalStateException("Unknown app.ohn.mode");
        };
    }
}
