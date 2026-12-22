package com.opeshealth.medisentria.foundation.settings;

import com.opeshealth.medisentria.foundation.Principal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Technical limits the operator sets at deployment, never from a screen. Each can only be made stricter than the built-in value. An unreadable or out-of-range value stops the
 * application from starting, so a typing mistake can never quietly widen a limit.
 */
@Component
public class DeploymentLimits {
    public static final int STEP_UP_CEILING_SECONDS = 900, STEP_UP_FLOOR_SECONDS = 60;
    public static final int SUPPORT_ACCESS_CEILING_MINUTES = 480, SUPPORT_ACCESS_FLOOR_MINUTES = 15;
    private final int stepUpSeconds, supportAccessMinutes;

    public DeploymentLimits(@Value("${MEDISENTRIA_STEP_UP_WINDOW_SECONDS:900}") String stepUp, @Value("${MEDISENTRIA_SUPPORT_MAX_ACCESS_MINUTES:480}") String supportAccess) {
        this.stepUpSeconds = within("MEDISENTRIA_STEP_UP_WINDOW_SECONDS", stepUp, STEP_UP_FLOOR_SECONDS, STEP_UP_CEILING_SECONDS);
        this.supportAccessMinutes = within("MEDISENTRIA_SUPPORT_MAX_ACCESS_MINUTES", supportAccess, SUPPORT_ACCESS_FLOOR_MINUTES, SUPPORT_ACCESS_CEILING_MINUTES);
        Principal.configureStepUpWindow(stepUpSeconds);
    }

    static int within(String name, String text, int floor, int ceiling) {
        int value;
        try { value = Integer.parseInt(text.trim()); } catch (NumberFormatException ex) { throw new IllegalStateException(name + " must be a whole number"); }
        if (value < floor || value > ceiling) throw new IllegalStateException(name + " must be between " + floor + " and " + ceiling);
        return value;
    }

    public int stepUpSeconds() { return stepUpSeconds; }
    public int supportAccessMinutes() { return supportAccessMinutes; }
}
