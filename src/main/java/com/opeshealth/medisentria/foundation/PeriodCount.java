package com.opeshealth.medisentria.foundation;

import java.time.*;
import java.util.UUID;

/** Internal: how many counted things of one kind fell in one calendar month (on the country's clock) at one facility. facility is null when the source names no registered facility. Raw: never return it to a caller without disclosure control. */
public record PeriodCount(String key, YearMonth month, UUID facility, long count) {
    public static java.sql.Timestamp start(YearMonth m) { return java.sql.Timestamp.from(m.atDay(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()); }
    /** The facility id in a reference written bare or as "facility:id"; null for any other reference. */
    public static UUID facilityId(String ref) {
        if (ref == null) return null;
        try { return UUID.fromString(ref.startsWith("facility:") ? ref.substring("facility:".length()) : ref); } catch (IllegalArgumentException e) { return null; }
    }
}
