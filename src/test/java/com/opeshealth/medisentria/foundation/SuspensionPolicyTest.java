package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import java.util.EnumSet;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class SuspensionPolicyTest {
    private final ApplicationContextRunner app = new ApplicationContextRunner().withBean(SuspensionPolicy.class);

    @Test void defaultsAreTheSafeOnes() {
        app.run(c -> {
            var r = c.getBean(SuspensionPolicy.class).rules();
            assertEquals(SuspensionPolicy.Mode.BLOCK_ALL_EXCEPT_REPORTING, r.mode());
            assertEquals(EnumSet.allOf(ReportingAction.class), r.allowed());
            assertTrue(r.requireContinuityReference());
            assertNull(r.platformRegister(), "no register means no cross-tenant effect");
        });
    }

    @Test void configuredValuesAreRead() {
        app.withPropertyValues("app.suspension.mode=BLOCK_WRITES", "app.suspension.allowed-reporting-actions=REPORT_CASE, SEND_NOTIFICATION",
            "app.suspension.require-continuity-reference=false", "app.suspension.platform-register-tenant-id=11111111-1111-1111-1111-111111111111").run(c -> {
                var r = c.getBean(SuspensionPolicy.class).rules();
                assertEquals(SuspensionPolicy.Mode.BLOCK_WRITES, r.mode());
                assertEquals(EnumSet.of(ReportingAction.REPORT_CASE, ReportingAction.SEND_NOTIFICATION), r.allowed());
                assertFalse(r.requireContinuityReference());
                assertNotNull(r.platformRegister());
            });
        app.withPropertyValues("app.suspension.allowed-reporting-actions=NONE").run(c -> assertTrue(c.getBean(SuspensionPolicy.class).rules().allowed().isEmpty()));
    }

    @Test void anyInvalidValueStopsStartUpWithAClearMessage() {
        for (String bad : new String[] {
                "app.suspension.mode=OFF", "app.suspension.mode=", "app.suspension.mode=block_all",
                "app.suspension.allowed-reporting-actions=REPORT_CASE,EXPORT_ALL", "app.suspension.allowed-reporting-actions=/api/v1/reports",
                "app.suspension.require-continuity-reference=no", "app.suspension.require-continuity-reference=",
                "app.suspension.platform-register-tenant-id=register", "app.suspension.platform-register-tenant-id=1-1-1-1-1",
                "app.suspension.platform-register-tenant-id=00000000-0000-0000-0000-000000000000" }) {
            app.withPropertyValues(bad).run(c -> {
                assertNotNull(c.getStartupFailure(), bad);
                Throwable t = c.getStartupFailure();
                while (t.getCause() != null && !String.valueOf(t.getMessage()).startsWith("Invalid app.suspension")) t = t.getCause();
                assertTrue(t.getMessage().startsWith("Invalid " + bad.substring(0, bad.indexOf('='))), bad + " -> " + t.getMessage());
            });
        }
    }
}
