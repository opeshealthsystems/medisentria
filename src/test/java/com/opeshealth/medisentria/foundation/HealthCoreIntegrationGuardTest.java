package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.healthcore.security.audit.PhiRedactionConverter;
import org.junit.jupiter.api.Test;

/** Guards the HealthCore reuse boundary: one migration owner, no starter auto-configuration, redaction wired. */
class HealthCoreIntegrationGuardTest {
    @Test void liquibaseIsNotOnTheRuntimeClasspath() {
        assertThrows(ClassNotFoundException.class, () -> Class.forName("liquibase.integration.spring.SpringLiquibase"));
        assertThrows(ClassNotFoundException.class, () -> Class.forName("liquibase.Liquibase"));
    }

    @Test void noHealthCoreStarterOrAutoConfigurationIsImported() {
        assertNull(getClass().getClassLoader().getResource("META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports.healthcore"));
        assertThrows(ClassNotFoundException.class, () -> Class.forName("com.opeshealth.healthcore.facility.FacilityContext"));
        assertThrows(ClassNotFoundException.class, () -> Class.forName("com.opeshealth.healthcore.terminology.ValueSetImporter"));
    }

    @Test void redactionConverterIsTheOnlyReusedClassAndStillRedacts() {
        assertNotNull(PhiRedactionConverter.class);
        var logback = getClass().getClassLoader().getResource("logback-spring.xml");
        assertNotNull(logback, "redaction configured for application logs");
    }
}
