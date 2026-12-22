package com.opeshealth.medisentria;

import static org.junit.jupiter.api.Assertions.*;

import java.util.TimeZone;
import org.junit.jupiter.api.Test;

class CountryDaysTest {
    @Test void theServerUsesTheCountrysDays() {
        TimeZone before = TimeZone.getDefault();
        try {
            Application.useCountryDays("Africa/Nairobi"); assertEquals("Africa/Nairobi", TimeZone.getDefault().getID());
            Application.useCountryDays(null); assertEquals("Africa/Douala", TimeZone.getDefault().getID());
            Application.useCountryDays("Not/AZone"); assertEquals("Africa/Douala", TimeZone.getDefault().getID(), "left alone; CountryProfile stops start-up with the reason");
        } finally { TimeZone.setDefault(before); }
    }
}
