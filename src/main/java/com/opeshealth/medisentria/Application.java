package com.opeshealth.medisentria;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class Application {
    public static void main(String[] args) {
        useCountryDays(System.getenv("MEDISENTRIA_TIMEZONE"));
        SpringApplication.run(Application.class, args);
    }

    /**
     * "Today", due dates and months follow the country's clock, not the server's: otherwise a birth or death just after local midnight is refused as being in the future. The database session takes the same zone.
     * Moments are still stored as absolute times. An unknown zone is reported by CountryProfile, which stops start-up.
     */
    static void useCountryDays(String configured) {
        String zone = configured == null || configured.isBlank() ? "Africa/Douala" : configured.trim();
        if (java.time.ZoneId.getAvailableZoneIds().contains(zone)) java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(zone));
    }
}
