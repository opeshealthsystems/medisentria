package com.opeshealth.medisentria.workflow;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.workflow.WorkflowRules.State;
import com.opeshealth.medisentria.workflow.WorkflowRules.Transition;
import java.util.List;
import org.junit.jupiter.api.Test;

/** CORE-10: the pure rules of a definition and its negative-path simulation. */
class WorkflowRulesTest {
    private static final List<State> S = List.of(new State("DRAFT", "INITIAL", 24), new State("REVIEW", "NORMAL", null), new State("DONE", "TERMINAL", null));
    private static final List<Transition> T = List.of(new Transition("DRAFT", "REVIEW", "district_officer"), new Transition("REVIEW", "DRAFT", "district_officer"), new Transition("REVIEW", "DONE", "clinical_reviewer"));

    @Test void aSoundDefinitionPasses() { assertNull(WorkflowRules.validate(S, T)); }

    @Test void unsoundDefinitionsAreNamedNotGuessed() {
        assertEquals("NO_STATES", WorkflowRules.validate(List.of(), List.of()));
        assertEquals("NEED_ONE_INITIAL_STATE", WorkflowRules.validate(List.of(new State("A", "NORMAL", null), new State("B", "TERMINAL", null)), List.of(new Transition("A", "B", "x"))));
        assertEquals("NEED_ONE_INITIAL_STATE", WorkflowRules.validate(List.of(new State("A", "INITIAL", null), new State("B", "INITIAL", null), new State("C", "TERMINAL", null)), List.of()));
        assertEquals("NEED_A_TERMINAL_STATE", WorkflowRules.validate(List.of(new State("A", "INITIAL", null), new State("B", "NORMAL", null)), List.of(new Transition("A", "B", "x"), new Transition("B", "A", "x"))));
        assertEquals("DUPLICATE_STATE", WorkflowRules.validate(List.of(new State("A", "INITIAL", null), new State("A", "TERMINAL", null)), List.of()));
        assertEquals("UNKNOWN_STATE_IN_TRANSITION", WorkflowRules.validate(S, List.of(new Transition("DRAFT", "NOWHERE", "x"))));
        assertEquals("TRANSITION_OUT_OF_TERMINAL_STATE", WorkflowRules.validate(S, List.of(new Transition("DRAFT", "REVIEW", "x"), new Transition("REVIEW", "DONE", "x"), new Transition("DONE", "DRAFT", "x"))));
        assertNull(WorkflowRules.validate(List.of(new State("A", "INITIAL", null), new State("B", "NORMAL", null), new State("C", "TERMINAL", null)), List.of(new Transition("A", "B", "x"), new Transition("B", "A", "x"), new Transition("B", "C", "x"))), "sending work back for rework is allowed");
        assertEquals("DUPLICATE_TRANSITION", WorkflowRules.validate(S, List.of(new Transition("DRAFT", "REVIEW", "x"), new Transition("DRAFT", "REVIEW", "y"), new Transition("REVIEW", "DONE", "x"))));
        assertEquals("DEAD_END_STATE", WorkflowRules.validate(S, List.of(new Transition("DRAFT", "REVIEW", "x"))));
        assertEquals("UNREACHABLE_STATE", WorkflowRules.validate(List.of(new State("A", "INITIAL", null), new State("B", "NORMAL", null), new State("C", "TERMINAL", null)), List.of(new Transition("A", "C", "x"), new Transition("B", "C", "x"))));
        assertEquals("CANNOT_REACH_END", WorkflowRules.validate(List.of(new State("A", "INITIAL", null), new State("B", "NORMAL", null), new State("C", "NORMAL", null), new State("D", "TERMINAL", null)),
            List.of(new Transition("A", "B", "x"), new Transition("A", "D", "x"), new Transition("B", "C", "x"), new Transition("C", "B", "x"))), "a trap loop with no way out is refused");
    }

    @Test void negativePathsAreFoundByDryRun() {
        assertEquals(-1, WorkflowRules.simulate(S, T, List.of("DRAFT", "REVIEW", "DONE")));
        assertEquals(-1, WorkflowRules.simulate(S, T, List.of("DRAFT", "REVIEW", "DRAFT", "REVIEW", "DONE")));
        assertEquals(1, WorkflowRules.simulate(S, T, List.of("DRAFT", "DONE")), "skipping review is invalid");
        assertEquals(0, WorkflowRules.simulate(S, T, List.of("REVIEW", "DONE")), "a path must start at the initial state");
        assertEquals(3, WorkflowRules.simulate(S, T, List.of("DRAFT", "REVIEW", "DONE", "DRAFT")), "nothing leaves a terminal state");
        assertEquals(0, WorkflowRules.simulate(S, T, List.of()));
    }
}
