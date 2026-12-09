package ru.college.statemachine;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import ru.college.statemachine.domain.*;
import ru.college.statemachine.domain.Model.*;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class StranglerRouterTest {
    @Test void migratedEventsUseOnlyTheNewEngine() {
        var router = new StranglerRouter(" submit, approve ");
        var legacy = List.of(new Transition("submit", "old"), new Transition("reject", "rejected"));
        var indexed = Map.of("submit", new Transition("submit", "new"));
        assertThat(router.find("submit", legacy, indexed).target()).isEqualTo("new");
        assertThat(router.find("reject", legacy, indexed).target()).isEqualTo("rejected");
        // Перенесённое событие не должно снова обрабатываться старым исполнителем.
        assertThat(router.find("approve", List.of(new Transition("approve", "old")), indexed)).isNull();
        assertThat(new StranglerRouter("*").usesIndexedEngine("anything")).isTrue();
        assertThat(new StranglerRouter("").usesIndexedEngine("submit")).isFalse();
    }

    @Test void allMigrationStagesPreserveBehaviorAndPrototypeIsolation() throws Exception {
        var json = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        Schema schema;
        try (var input = getClass().getResourceAsStream("/examples/order-v2.json")) {
            schema = new SchemaValidator().validate(json.readTree(input));
        }
        var revision = new Revision("test", 1, schema);
        var clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        var legacy = new StateMachine(revision);
        for (String events : List.of("", "submit,approve", "*")) {
            var prototype = new MachinePrototype(revision);
            var machine = prototype.copy();
            var baseline = legacy.copy();
            var router = new StranglerRouter(events);
            for (String[] attempt : List.of(
                    new String[]{"approve", "{"}, new String[]{"submit", "{"},
                    new String[]{" submit ", "{}"}, new String[]{"revise", ""},
                    new String[]{"submit", "null"}, new String[]{"approve", "[]"},
                    new String[]{"archive", "{}"}, new String[]{"unknown", ""})) {
                assertThat(machine.dispatch(attempt[0], attempt[1], json, clock, router))
                    .isEqualTo(baseline.dispatch(attempt[0], attempt[1], json, clock));
            }
            assertThat(machine.snapshot("id")).isEqualTo(baseline.snapshot("id"));
            assertThat(prototype.copy().snapshot("other").stateId()).isEqualTo("draft");
            assertThat(prototype.copy().snapshot("other").history()).isEmpty();
        }
    }
}
