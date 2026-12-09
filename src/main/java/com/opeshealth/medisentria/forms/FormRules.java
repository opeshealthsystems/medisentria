package com.opeshealth.medisentria.forms;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;

/** Pure rules for form definitions and responses, testable without a database. No expressions: branching is "show this field when an earlier field equals a value". */
public final class FormRules {
    private FormRules() {}
    public record Field(String id, String type, boolean required, String labelEn, String labelFr, List<String> choices, BigDecimal min, BigDecimal max, String showIfField, String showIfValue, String justificationRef) {}

    static final Set<String> TYPES = Set.of("TEXT", "NUMBER", "DATE", "CHOICE", "BOOLEAN", "IDENTIFIER");
    /** Field names that look like they collect a person's identity: they must be declared as IDENTIFIER with a justification, never smuggled in as free text. */
    static final Pattern LOOKS_LIKE_IDENTIFIER = Pattern.compile(".*(name|phone|mobile|email|nid|passport|address|birth|dob|national|ssn|idnum|id_number).*");
    static final Pattern FIELD_ID = Pattern.compile("[a-z][a-z0-9_]{0,39}");

    /** First problem with a definition, or null. */
    public static String validate(List<Field> fields) {
        if (fields.isEmpty()) return "NO_FIELDS";
        Map<String, Field> byId = new LinkedHashMap<>();
        for (Field f : fields) {
            if (!FIELD_ID.matcher(f.id()).matches()) return "BAD_FIELD_ID";
            if (byId.putIfAbsent(f.id(), f) != null) return "DUPLICATE_FIELD";
            if (!TYPES.contains(f.type())) return "BAD_FIELD_TYPE";
            if (f.labelEn() == null || f.labelEn().isBlank() || f.labelFr() == null || f.labelFr().isBlank()) return "MISSING_TRANSLATION";
            if (f.type().equals("CHOICE") && (f.choices() == null || f.choices().size() < 2)) return "CHOICE_NEEDS_OPTIONS";
            if (!f.type().equals("CHOICE") && f.choices() != null && !f.choices().isEmpty()) return "CHOICES_ON_NON_CHOICE";
            if ((f.min() != null || f.max() != null) && !f.type().equals("NUMBER")) return "RANGE_ON_NON_NUMBER";
            if (f.min() != null && f.max() != null && f.min().compareTo(f.max()) > 0) return "BAD_RANGE";
            if (f.type().equals("IDENTIFIER") && (f.justificationRef() == null || f.justificationRef().isBlank())) return "IDENTIFIER_NEEDS_JUSTIFICATION";
            if (!f.type().equals("IDENTIFIER") && LOOKS_LIKE_IDENTIFIER.matcher(f.id()).matches()) return "IDENTIFIER_MUST_BE_DECLARED";
        }
        List<String> seen = new ArrayList<>();
        for (Field f : fields) {
            if (f.showIfField() != null) {
                Field src = byId.get(f.showIfField());
                if (src == null || !seen.contains(f.showIfField()) || f.showIfValue() == null) return "BAD_BRANCH";
                boolean okValue = src.type().equals("BOOLEAN") ? Set.of("true", "false").contains(f.showIfValue()) : src.type().equals("CHOICE") && src.choices().contains(f.showIfValue());
                if (!okValue) return "BAD_BRANCH";
            }
            seen.add(f.id());
        }
        return null;
    }

    private static boolean visible(Field f, Map<String, String> answers, Map<String, Field> byId) {
        if (f.showIfField() == null) return true;
        Field src = byId.get(f.showIfField());
        return visible(src, answers, byId) && f.showIfValue().equals(answers.get(src.id()));
    }

    /** First problem with a response against its exact form version, or null. Hidden fields must be absent; visible required fields must be present. */
    public static String check(List<Field> fields, Map<String, String> answers) {
        Map<String, Field> byId = new LinkedHashMap<>(); fields.forEach(f -> byId.put(f.id(), f));
        for (String k : answers.keySet()) if (!byId.containsKey(k)) return "UNKNOWN_FIELD";
        for (Field f : fields) {
            String v = answers.get(f.id());
            if (!visible(f, answers, byId)) { if (v != null) return "ANSWER_FOR_HIDDEN_FIELD"; continue; }
            if (v == null || v.isBlank()) { if (f.required()) return "REQUIRED_MISSING"; continue; }
            switch (f.type()) {
                case "NUMBER" -> { try { BigDecimal n = new BigDecimal(v); if ((f.min() != null && n.compareTo(f.min()) < 0) || (f.max() != null && n.compareTo(f.max()) > 0)) return "OUT_OF_RANGE"; } catch (NumberFormatException e) { return "NOT_A_NUMBER"; } }
                case "DATE" -> { try { LocalDate.parse(v); } catch (Exception e) { return "NOT_A_DATE"; } }
                case "BOOLEAN" -> { if (!Set.of("true", "false").contains(v)) return "NOT_A_BOOLEAN"; }
                case "CHOICE" -> { if (!f.choices().contains(v)) return "NOT_AN_OPTION"; }
                case "IDENTIFIER" -> { if (!v.matches("[A-Za-z0-9_.:/#-]{1,100}")) return "BAD_IDENTIFIER"; }
                default -> { if (v.length() > 500) return "TOO_LONG"; }
            }
        }
        return null;
    }
}
