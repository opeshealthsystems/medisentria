package com.opeshealth.medisentria.workflow;

import java.util.*;

/** The pure rules of a workflow definition, testable without a database. A definition contains only states and role-guarded transitions: no expressions, no code. */
public final class WorkflowRules {
    private WorkflowRules() {}
    public record State(String key, String kind, Integer timeoutHours) {}
    public record Transition(String from, String to, String role) {}

    /** Returns the first problem with a definition, or null when it is sound. */
    public static String validate(List<State> states, List<Transition> transitions) {
        if (states.isEmpty()) return "NO_STATES";
        Set<String> keys = new HashSet<>();
        for (State s : states) if (!keys.add(s.key())) return "DUPLICATE_STATE";
        if (states.stream().filter(s -> s.kind().equals("INITIAL")).count() != 1) return "NEED_ONE_INITIAL_STATE";
        if (states.stream().noneMatch(s -> s.kind().equals("TERMINAL"))) return "NEED_A_TERMINAL_STATE";
        Map<String, String> kind = new HashMap<>(); states.forEach(s -> kind.put(s.key(), s.kind()));
        Set<String> seen = new HashSet<>();
        for (Transition t : transitions) {
            if (!keys.contains(t.from()) || !keys.contains(t.to())) return "UNKNOWN_STATE_IN_TRANSITION";
            if (kind.get(t.from()).equals("TERMINAL")) return "TRANSITION_OUT_OF_TERMINAL_STATE";
            if (kind.get(t.to()).equals("INITIAL")) return "TRANSITION_INTO_INITIAL_STATE";
            if (!seen.add(t.from() + ">" + t.to())) return "DUPLICATE_TRANSITION";
        }
        for (State s : states) if (!s.kind().equals("TERMINAL") && transitions.stream().noneMatch(t -> t.from().equals(s.key()))) return "DEAD_END_STATE";
        // Every state must be reachable from the initial state, and a terminal state must be reachable from every state (no trap loops).
        String initial = states.stream().filter(s -> s.kind().equals("INITIAL")).findFirst().get().key();
        Set<String> reach = closure(initial, transitions, false);
        if (!reach.containsAll(keys)) return "UNREACHABLE_STATE";
        for (State s : states) if (!s.kind().equals("TERMINAL") && closure(s.key(), transitions, false).stream().noneMatch(k -> kind.get(k).equals("TERMINAL"))) return "CANNOT_REACH_END";
        return null;
    }
    private static Set<String> closure(String start, List<Transition> ts, boolean unused) {
        Set<String> out = new HashSet<>(); Deque<String> q = new ArrayDeque<>(List.of(start)); out.add(start);
        while (!q.isEmpty()) { String c = q.poll(); for (Transition t : ts) if (t.from().equals(c) && out.add(t.to())) q.add(t.to()); }
        return out;
    }

    /** Dry-runs a path of state keys from the initial state and returns the index of the first invalid step, or -1 when every step is allowed. */
    public static int simulate(List<State> states, List<Transition> transitions, List<String> path) {
        String initial = states.stream().filter(s -> s.kind().equals("INITIAL")).findFirst().map(State::key).orElse(null);
        if (path.isEmpty() || !path.getFirst().equals(initial)) return 0;
        Map<String, String> kind = new HashMap<>(); states.forEach(s -> kind.put(s.key(), s.kind()));
        for (int i = 1; i < path.size(); i++) {
            String from = path.get(i - 1), to = path.get(i);
            if ("TERMINAL".equals(kind.get(from)) || transitions.stream().noneMatch(t -> t.from().equals(from) && t.to().equals(to))) return i;
        }
        return -1;
    }
}
