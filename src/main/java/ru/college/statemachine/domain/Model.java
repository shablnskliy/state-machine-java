package ru.college.statemachine.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/** Неизменяемые объекты: безопасно делить схему между копиями автомата. */
public final class Model {
    private Model() {}
    public record Transition(String event, String target) {}
    public record State(String id, String label, List<Transition> transitions) {
        public State { transitions = List.copyOf(transitions); }
    }
    public record Schema(String id, String title, String initial, List<State> states) {
        public Schema { states = List.copyOf(states); }
    }
    public record Revision(String id, long number, Schema schema) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record EventResult(String status, String event, String from, String to,
                              String rawPayload, Instant at) {}
    public record Snapshot(String id, Revision revision, String stateId, List<EventResult> history) {
        public Snapshot { history = List.copyOf(history); }
    }
}
