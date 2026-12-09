package com.opeshealth.medisentria.forms;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.forms.FormRules.Field;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** CORE-11: the pure rules for form definitions and responses. */
class FormRulesTest {
    private static Field f(String id, String type, boolean req) { return new Field(id, type, req, "En " + id, "Fr " + id, null, null, null, null, null, null); }
    private static Field choice(String id, boolean req, String... opts) { return new Field(id, "CHOICE", req, "En", "Fr", List.of(opts), null, null, null, null, null); }
    private static Field showIf(Field base, String field, String value) { return new Field(base.id(), base.type(), base.required(), "En", "Fr", base.choices(), base.min(), base.max(), field, value, null); }
    private static final List<Field> FORM = List.of(f("visit_date", "DATE", true), new Field("age_years", "NUMBER", true, "En", "Fr", null, BigDecimal.ZERO, new BigDecimal("120"), null, null, null),
        choice("fever", true, "YES", "NO"), showIf(f("fever_days", "NUMBER", true), "fever", "YES"), f("notes", "TEXT", false));

    @Test void soundFormPasses() { assertNull(FormRules.validate(FORM)); }

    @Test void unsoundDefinitionsAreNamed() {
        assertEquals("NO_FIELDS", FormRules.validate(List.of()));
        assertEquals("DUPLICATE_FIELD", FormRules.validate(List.of(f("a", "TEXT", false), f("a", "TEXT", false))));
        assertEquals("BAD_FIELD_ID", FormRules.validate(List.of(f("Bad Id", "TEXT", false))));
        assertEquals("MISSING_TRANSLATION", FormRules.validate(List.of(new Field("a", "TEXT", false, "English", " ", null, null, null, null, null, null))));
        assertEquals("CHOICE_NEEDS_OPTIONS", FormRules.validate(List.of(new Field("a", "CHOICE", false, "En", "Fr", List.of("ONLY"), null, null, null, null, null))));
        assertEquals("RANGE_ON_NON_NUMBER", FormRules.validate(List.of(new Field("a", "TEXT", false, "En", "Fr", null, BigDecimal.ONE, null, null, null, null))));
        assertEquals("BAD_RANGE", FormRules.validate(List.of(new Field("a", "NUMBER", false, "En", "Fr", null, BigDecimal.TEN, BigDecimal.ONE, null, null, null))));
        assertEquals("BAD_BRANCH", FormRules.validate(List.of(showIf(f("a", "TEXT", false), "later", "YES"), choice("later", false, "YES", "NO"))), "a field can only depend on an earlier one");
        assertEquals("BAD_BRANCH", FormRules.validate(List.of(choice("c", false, "YES", "NO"), showIf(f("a", "TEXT", false), "c", "MAYBE"))), "the branch value must be a real option");
    }

    @Test void unnecessaryIdentifiersAreNotCollectedByStealth() {
        assertEquals("IDENTIFIER_MUST_BE_DECLARED", FormRules.validate(List.of(f("patient_name", "TEXT", true))));
        assertEquals("IDENTIFIER_MUST_BE_DECLARED", FormRules.validate(List.of(f("phone_number", "NUMBER", false))));
        assertEquals("IDENTIFIER_MUST_BE_DECLARED", FormRules.validate(List.of(f("date_of_birth", "DATE", false))));
        assertEquals("IDENTIFIER_NEEDS_JUSTIFICATION", FormRules.validate(List.of(f("patient_name", "IDENTIFIER", true))));
        assertNull(FormRules.validate(List.of(new Field("patient_name", "IDENTIFIER", true, "En", "Fr", null, null, null, null, null, "justification:case-follow-up"))));
    }

    @Test void responsesAreCheckedAgainstTheirVersion() {
        Map<String, String> ok = Map.of("visit_date", "2026-12-01", "age_years", "34", "fever", "YES", "fever_days", "3");
        assertNull(FormRules.check(FORM, ok));
        assertNull(FormRules.check(FORM, Map.of("visit_date", "2026-12-01", "age_years", "34", "fever", "NO")), "a hidden follow-up question is not required");
        assertEquals("ANSWER_FOR_HIDDEN_FIELD", FormRules.check(FORM, Map.of("visit_date", "2026-12-01", "age_years", "34", "fever", "NO", "fever_days", "3")));
        assertEquals("REQUIRED_MISSING", FormRules.check(FORM, Map.of("visit_date", "2026-12-01", "age_years", "34", "fever", "YES")), "a shown required question must be answered");
        assertEquals("REQUIRED_MISSING", FormRules.check(FORM, Map.of("age_years", "34", "fever", "NO")));
        assertEquals("OUT_OF_RANGE", FormRules.check(FORM, Map.of("visit_date", "2026-12-01", "age_years", "200", "fever", "NO")));
        assertEquals("NOT_A_NUMBER", FormRules.check(FORM, Map.of("visit_date", "2026-12-01", "age_years", "abc", "fever", "NO")));
        assertEquals("NOT_A_DATE", FormRules.check(FORM, Map.of("visit_date", "yesterday", "age_years", "3", "fever", "NO")));
        assertEquals("NOT_AN_OPTION", FormRules.check(FORM, Map.of("visit_date", "2026-12-01", "age_years", "3", "fever", "MAYBE")));
        assertEquals("UNKNOWN_FIELD", FormRules.check(FORM, Map.of("visit_date", "2026-12-01", "age_years", "3", "fever", "NO", "smuggled", "x")), "a field not on this version is refused");
    }
}
