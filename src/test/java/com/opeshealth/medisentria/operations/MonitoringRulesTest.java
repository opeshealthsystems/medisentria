package com.opeshealth.medisentria.operations;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class MonitoringRulesTest {
    @Test void burnRateAndRecovery() {
        assertEquals(50.0, MonitoringRules.burnRate(0.999, 0.95));
        assertEquals(1.0, MonitoringRules.burnRate(0.99, 0.99));
        assertTrue(MonitoringRules.breached(0.99, 0.98)); assertFalse(MonitoringRules.breached(0.99, 0.99));
        assertTrue(MonitoringRules.recovered(0.99, 0.99)); assertFalse(MonitoringRules.recovered(0.99, 0.989));
        assertThrows(IllegalArgumentException.class, () -> MonitoringRules.burnRate(1.0, 0.5));
    }
    @Test void telemetryRefusesPersonalLookingValues() {
        assertFalse(MonitoringRules.looksPersonal("svc:api-gateway"));
        assertFalse(MonitoringRules.looksPersonal("metric:availability-5m"));
        assertTrue(MonitoringRules.looksPersonal("patient:123"));
        assertTrue(MonitoringRules.looksPersonal("psn:abcdef1234"));
        assertTrue(MonitoringRules.looksPersonal("user@example.org"));
        assertTrue(MonitoringRules.looksPersonal("ref-2376000000"));
        assertTrue(MonitoringRules.looksPersonal("invoice:7"));
    }
}
