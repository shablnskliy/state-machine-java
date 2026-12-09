package ru.college.statemachine.domain;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import static ru.college.statemachine.domain.Model.*;

/** Исполнитель не зависит от HTTP. Синхронизацию обеспечивает владелец сессии. */
public final class StateMachine implements Iterable<Transition> {
    private final Revision revision;
    private final Map<String, State> states;
    private final Map<String, Map<String, Transition>> transitionIndex;
    private static final StranglerRouter LEGACY = new StranglerRouter("");
    private String stateId;
    private final List<EventResult> history = new ArrayList<>();

    public StateMachine(Revision revision) {
        this.revision = revision;
        states = revision.schema().states().stream().collect(Collectors.toUnmodifiableMap(State::id, Function.identity()));
        transitionIndex = states.values().stream().collect(Collectors.toUnmodifiableMap(
            State::id, state -> state.transitions().stream().collect(
                Collectors.toUnmodifiableMap(Transition::event, Function.identity()))));
        stateId = revision.schema().initial();
    }
    /** Prototype: копируем изменяемые данные, неизменяемая схема остаётся общей. */
    public StateMachine copy() {
        StateMachine copy = new StateMachine(revision);
        copy.stateId = stateId;
        copy.history.addAll(history);
        return copy;
    }
    /** Iterator: независимый обход исходящих переходов текущего состояния. */
    @Override public Iterator<Transition> iterator() { return states.get(stateId).transitions().iterator(); }

    public EventResult dispatch(String name, String payloadText, ObjectMapper json, Clock clock) {
        return dispatch(name, payloadText, json, clock, LEGACY);
    }

    public EventResult dispatch(String name, String payloadText, ObjectMapper json, Clock clock,
                                StranglerRouter router) {
        String event = Text.trim(name), raw = Text.trim(payloadText), from = stateId;
        Transition found = router.find(event, this, transitionIndex.get(stateId));
        String status = "illegal";
        String to = null;
        if (found != null) {
            status = "accepted";
            if (!raw.isEmpty()) {
                try { json.readTree(raw); }
                catch (JsonProcessingException e) { status = "invalid-payload"; }
            }
            if (status.equals("accepted")) { to = found.target(); stateId = to; }
        }
        EventResult result = new EventResult(status, event, from, to, raw, clock.instant());
        history.add(result);
        return result;
    }
    public Snapshot snapshot(String id) { return new Snapshot(id, revision, stateId, history); }
}
