package com.opeshealth.medisentria.foundation;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.RowMapper;

/**
 * One shared keyset (cursor) paging helper. Lists are ordered newest first by (timestamp desc, id desc); the cursor is the
 * last row served, so a row is never lost or repeated while the list grows. The cursor is opaque text "micros_uuid" (the
 * same shape the access register already used). Services keep returning the first page to old callers; controllers answer
 * with the plain JSON array and put the next cursor in the X-Next-Cursor header, so array consumers keep working.
 * Tenant, facility scope, gates and suppression stay in each service's own SQL: the cursor only narrows what is already allowed.
 */
public final class Keyset {
    private Keyset() {}
    public static final String HEADER = "X-Next-Cursor";
    public static final int DEFAULT_SIZE = 200;
    public static final int MAX_SIZE = 200;
    /** Predicate to append to a where clause; bind with args(after). Use after the list's own filters, with the ordering columns written out. */
    public static String seek(String atColumn, String idColumn) {
        return "(?::timestamptz is null or (" + atColumn + "," + idColumn + ") < (?::timestamptz, ?::uuid))";
    }
    public static String order(String atColumn, String idColumn) { return " order by " + atColumn + " desc, " + idColumn + " desc "; }

    public record After(Timestamp at, UUID id) {
        public static final After START = new After(null, null);
        /** The three bind values for seek(): at, at, id. */
        public Object[] args() { return new Object[] { at, at, id }; }
    }
    public record Keyed<T>(T item, Instant at, UUID id) {}
    public record Page<T>(List<T> items, String nextCursor) {
        public ResponseEntity<List<T>> response() {
            var b = ResponseEntity.ok();
            if (nextCursor != null) b.header(HEADER, nextCursor).header("Access-Control-Expose-Headers", HEADER);
            return b.body(items);
        }
    }

    /** A page whose body is one object (not an array) that carries the page's rows; the cursor still travels in the header. */
    public record Paged<T>(T item, String nextCursor) {
        public ResponseEntity<T> response() {
            var b = ResponseEntity.ok();
            if (nextCursor != null) b.header(HEADER, nextCursor).header("Access-Control-Expose-Headers", HEADER);
            return b.body(item);
        }
    }

    public static After after(String cursor) {
        if (cursor == null || cursor.isBlank()) return After.START;
        try {
            String[] parts = Check.match(cursor, Check.OPAQUE, "cursor").split("_", 2);
            return new After(Timestamp.from(Instant.EPOCH.plus(Long.parseLong(parts[0]), ChronoUnit.MICROS)), UUID.fromString(parts[1]));
        } catch (RuntimeException ex) { throw new IllegalArgumentException("Invalid cursor"); }
    }
    /** Page size: the old fixed limit unless a smaller one is asked for. */
    public static int size(Integer limit) { return limit == null ? DEFAULT_SIZE : Math.max(1, Math.min(limit, MAX_SIZE)); }

    /** Maps a row and remembers its ordering key; the select must expose both columns. */
    public static <T> RowMapper<Keyed<T>> keyed(RowMapper<T> mapper, String atColumn, String idColumn) {
        return (rs, i) -> new Keyed<>(mapper.mapRow(rs, i), rs.getObject(atColumn, java.time.OffsetDateTime.class).toInstant(), rs.getObject(idColumn, UUID.class));
    }

    /** rows were read with limit size+1: the extra row only proves another page exists. */
    public static <T> Page<T> page(List<Keyed<T>> rows, int size) {
        List<T> items = new ArrayList<>();
        for (int i = 0; i < Math.min(size, rows.size()); i++) items.add(rows.get(i).item());
        String next = null;
        if (rows.size() > size) {
            Keyed<T> last = rows.get(size - 1);
            next = ChronoUnit.MICROS.between(Instant.EPOCH, last.at()) + "_" + last.id();
        }
        return new Page<>(items, next);
    }

    /** Bind values in order: the leading values (may include nulls), then the cursor triple for seek(), then the row limit size+1. */
    public static Object[] binds(AfterRef after, int size, Object... leading) {
        List<Object> all = new ArrayList<>(java.util.Arrays.asList(leading));
        for (Object o : after.args()) all.add(o);
        all.add(size + 1);
        return all.toArray();
    }
    public static Object[] binds(After after, int size, Object... leading) {
        List<Object> all = new ArrayList<>(java.util.Arrays.asList(leading));
        for (Object o : after.args()) all.add(o);
        all.add(size + 1);
        return all.toArray();
    }

    /**
     * Keyset page of records that are read by id (the service builds each view from its id): "select id, created_at from table where tenant_id=?"
     * + extra filter (starts with " and ", binds in leading after the tenant) + cursor + order. The service applies its gate before calling.
     */
    public static <T> Page<T> ofIds(org.springframework.jdbc.core.JdbcTemplate db, String table, String idColumn, String extraWhere, UUID tenantId, Object[] extraBinds,
                                    String cursor, Integer limit, java.util.function.Function<UUID, T> view) {
        return ofIds(db, table, idColumn, "created_at", extraWhere, tenantId, extraBinds, cursor, limit, view);
    }

    /** As above for a list ordered by another timestamp column (for example detected_at). */
    public static <T> Page<T> ofIds(org.springframework.jdbc.core.JdbcTemplate db, String table, String idColumn, String atColumn, String extraWhere, UUID tenantId, Object[] extraBinds,
                                    String cursor, Integer limit, java.util.function.Function<UUID, T> view) {
        var after = after(cursor);
        int size = size(limit);
        Object[] leading = new Object[1 + extraBinds.length];
        leading[0] = tenantId;
        System.arraycopy(extraBinds, 0, leading, 1, extraBinds.length);
        // Columns may carry an alias prefix (c.child_id); they are re-labelled so the row mapper does not depend on how they are written.
        var rows = db.query("select " + idColumn + " as k_id, " + atColumn + " as k_at from " + table + " where tenant_id=?" + extraWhere + " and " + seek(atColumn, idColumn) + order(atColumn, idColumn) + "limit ?",
            keyed((rs, i) -> rs.getObject("k_id", UUID.class), "k_at", "k_id"), binds(after, size, leading));
        var pg = page(rows, size);
        return new Page<>(pg.items().stream().map(view).toList(), pg.nextCursor());
    }

    /**
     * ofIds with the shared list filter: the period (on periodColumn) runs in SQL, status and search on each built row (see filled). keep receives the row; the service applies its gate before calling.
     */
    public static <T> Page<T> filteredIds(org.springframework.jdbc.core.JdbcTemplate db, String table, String idColumn, String atColumn, String periodColumn, UUID tenantId, ListFilter filter,
                                          String cursor, Integer limit, java.util.function.Function<UUID, T> view, java.util.function.Predicate<T> keep) {
        java.util.function.BiFunction<String, Integer, Page<T>> raw = (c, n) -> ofIds(db, table, idColumn, atColumn, ListFilter.period(periodColumn), tenantId, filter.periodBinds(), c, n, view);
        return filter.scans() ? filled(cursor, limit, raw, keep) : raw.apply(cursor, limit);
    }

    /** A filter written in SQL: a condition that starts with " and " (or is empty) and its binds. Columns are named with their table, as in "ex_export.state". */
    public record Where(String sql, List<Object> binds) {
        public static Where start() { return new Where("", List.of()); }
        public Where and(String condition, Object... values) {
            List<Object> all = new ArrayList<>(binds); all.addAll(java.util.Arrays.asList(values));
            return new Where(sql + " and " + condition, all);
        }
    }
    /** ofIds with the shared list filter for long lists: the period, and the status and search as written by the service, all run in SQL, so one page costs one page however long the list is. */
    public static <T> Page<T> filteredIds(org.springframework.jdbc.core.JdbcTemplate db, String table, String idColumn, String atColumn, String periodColumn, UUID tenantId, ListFilter filter, Where where,
                                          String cursor, Integer limit, java.util.function.Function<UUID, T> view) {
        List<Object> binds = new ArrayList<>(java.util.Arrays.asList(filter.periodBinds())); binds.addAll(where.binds());
        return ofIds(db, table, idColumn, atColumn, ListFilter.period(periodColumn) + where.sql(), tenantId, binds.toArray(), cursor, limit, view);
    }

    /** Reads every page of a list (for reports and other totals that must not depend on the page size). The fetch is called with (cursor, page size) and must not re-run the caller's gate. */
    public static <T> List<T> all(java.util.function.BiFunction<String, Integer, Page<T>> fetch) {
        List<T> out = new ArrayList<>();
        String cursor = null;
        do {
            Page<T> pg = fetch.apply(cursor, MAX_SIZE);
            out.addAll(pg.items());
            cursor = pg.nextCursor();
        } while (cursor != null);
        return out;
    }

    /** Sequence-ordered lists (newest first by a bigint seq): the cursor is the last seq served. */
    public static Long afterSeq(String cursor) {
        if (cursor == null || cursor.isBlank()) return null;
        try { return Long.parseLong(Check.match(cursor, Check.OPAQUE, "cursor")); } catch (RuntimeException ex) { throw new IllegalArgumentException("Invalid cursor"); }
    }
    /** rows were read with limit size+1 in seq desc order. */
    public static <T> Page<T> seqPage(List<T> rows, int size, java.util.function.ToLongFunction<T> seq) {
        List<T> items = new ArrayList<>(rows.subList(0, Math.min(size, rows.size())));
        return new Page<>(items, rows.size() > size ? String.valueOf(seq.applyAsLong(items.getLast())) : null);
    }

    /** Newest-first lists whose key is a text reference (a sensor reference, characters limited by Check.OPAQUE): the cursor is "micros_reference" of the last row served. */
    public record AfterRef(Timestamp at, String ref) {
        public static final AfterRef START = new AfterRef(null, null);
        /** The three bind values for seekRef(): at, at, ref. */
        public Object[] args() { return new Object[] { at, at, ref }; }
    }
    public static String seekRef(String atColumn, String refColumn) { return "(?::timestamptz is null or (" + atColumn + "," + refColumn + ") < (?::timestamptz, ?::text))"; }
    public static AfterRef afterRef(String cursor) {
        if (cursor == null || cursor.isBlank()) return AfterRef.START;
        try {
            String[] parts = Check.match(cursor, Check.OPAQUE, "cursor").split("_", 2);
            return new AfterRef(Timestamp.from(Instant.EPOCH.plus(Long.parseLong(parts[0]), ChronoUnit.MICROS)), Check.match(parts[1], Check.OPAQUE, "cursor"));
        } catch (RuntimeException ex) { throw new IllegalArgumentException("Invalid cursor"); }
    }
    /** rows were read with limit size+1 in (at desc, reference desc) order. */
    public static <T> Page<T> refPage(List<T> rows, int size, java.util.function.Function<T, Instant> at, java.util.function.Function<T, String> ref) {
        List<T> items = new ArrayList<>(rows.subList(0, Math.min(size, rows.size())));
        String next = rows.size() > size ? ChronoUnit.MICROS.between(Instant.EPOCH, at.apply(items.getLast())) + "_" + ref.apply(items.getLast()) : null;
        return new Page<>(items, next);
    }

    /** Most rows read by one request for a list whose filter can only be applied after each row is built. */
    public static final int SCAN_BUDGET = 2000;

    /**
     * Page of a list with a filter that is applied after each row is built (a derived status, a text search over the built view). Reads raw keyset pages of the requested size
     * until enough rows pass the filter, the list ends, or the scan budget is spent; in the last case the page may be short (even empty) but still carries the cursor, so a
     * later page can continue. The page may hold up to one raw page more than asked. Rows that pass are never skipped or repeated.
     */
    public static <T> Page<T> filled(String cursor, Integer limit, java.util.function.BiFunction<String, Integer, Page<T>> raw, java.util.function.Predicate<T> keep) {
        int size = size(limit);
        List<T> out = new ArrayList<>();
        String next = cursor;
        int scanned = 0;
        do {
            Page<T> pg = raw.apply(next, size);
            scanned += size;
            for (T item : pg.items()) if (keep.test(item)) out.add(item);
            next = pg.nextCursor();
        } while (next != null && out.size() < size && scanned < SCAN_BUDGET);
        return new Page<>(out, next);
    }

    /**
     * Governance registers (policies, protocols, purposes) list the versions awaiting a decision and the versions in force first. Those are always all returned on the
     * first page (they are the ones a person must see); the rest of the history follows newest first by keyset, and later pages hold history only.
     */
    public static <T> Page<T> register(String cursor, java.util.function.Supplier<List<T>> pinned, java.util.function.Supplier<Page<T>> history) {
        Page<T> h = history.get();
        if (cursor != null && !cursor.isBlank()) return h;
        List<T> items = new ArrayList<>(pinned.get());
        items.addAll(h.items());
        return new Page<>(items, h.nextCursor());
    }
}
