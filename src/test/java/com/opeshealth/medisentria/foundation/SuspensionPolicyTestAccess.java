package com.opeshealth.medisentria.foundation;

import org.springframework.test.util.ReflectionTestUtils;

/** Test-only replacement of the start-up policy, so one application context can exercise every mode. */
public final class SuspensionPolicyTestAccess {
    private SuspensionPolicyTestAccess() {}
    public static void set(SuspensionPolicy policy, SuspensionPolicy.Rules rules) { ReflectionTestUtils.setField(policy, "rules", rules); }
}
