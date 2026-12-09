package ru.college.statemachine.domain;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import ru.college.statemachine.domain.Model.Transition;

/**
 * Strangler Fig: постепенно заменяет старый поиск переходов новым.
 * Состояние и журнал принадлежат одному автомату при любом маршруте.
 */
public final class StranglerRouter {
    private final Set<String> migratedEvents;

    public StranglerRouter(String events) {
        migratedEvents = Arrays.stream(events.split(","))
            .map(String::trim).filter(event -> !event.isEmpty()).collect(Collectors.toUnmodifiableSet());
    }

    public boolean usesIndexedEngine(String event) {
        return migratedEvents.contains("*") || migratedEvents.contains(event);
    }

    public Transition find(String event, Iterable<Transition> legacyTransitions,
                           Map<String, Transition> indexedTransitions) {
        if (usesIndexedEngine(event)) {
            return indexedTransitions.get(event);
        }
        // Старый исполнитель продолжает обслуживать ещё не перенесённые события.
        for (Transition transition : legacyTransitions) {
            if (transition.event().equals(event)) {
                return transition;
            }
        }
        return null;
    }
}
