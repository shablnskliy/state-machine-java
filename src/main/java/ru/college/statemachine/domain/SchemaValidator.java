package ru.college.statemachine.domain;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;
import ru.college.statemachine.api.ApiException;
import java.util.*;
import static ru.college.statemachine.domain.Model.*;

@Component
public class SchemaValidator {
    public Schema validate(JsonNode value) {
        object(value, "schema");
        String id = name(value.get("id"), "id");
        String title = name(value.get("title"), "title");
        String initial = name(value.get("initial"), "initial");
        JsonNode nodes = value.get("states");
        if (nodes == null || !nodes.isArray() || nodes.isEmpty()) fail("states", "ожидается непустой массив");
        Set<String> ids = new HashSet<>();
        List<State> states = new ArrayList<>();
        for (int i = 0; i < nodes.size(); i++) {
            String p = "states[" + i + "]";
            JsonNode node = nodes.get(i);
            object(node, p);
            String stateId = name(node.get("id"), p + ".id");
            if (!ids.add(stateId)) fail(p + ".id", "повтор состояния «" + stateId + "»");
            String label = name(node.get("label"), p + ".label");
            JsonNode edges = node.get("transitions");
            if (edges == null || !edges.isArray()) fail(p + ".transitions", "ожидается массив");
            Set<String> events = new HashSet<>();
            List<Transition> transitions = new ArrayList<>();
            for (int j = 0; j < edges.size(); j++) {
                String t = p + ".transitions[" + j + "]";
                JsonNode edge = edges.get(j);
                object(edge, t);
                String event = name(edge.get("event"), t + ".event");
                if (!events.add(event)) fail(t + ".event", "повтор события «" + event + "»");
                transitions.add(new Transition(event, name(edge.get("target"), t + ".target")));
            }
            states.add(new State(stateId, label, transitions));
        }
        if (!ids.contains(initial)) fail("initial", "начальное состояние отсутствует");
        for (int i = 0; i < states.size(); i++) {
            List<Transition> edges = states.get(i).transitions();
            for (int j = 0; j < edges.size(); j++) {
                if (!ids.contains(edges.get(j).target()))
                    fail("states[" + i + "].transitions[" + j + "].target", "целевое состояние отсутствует");
            }
        }
        return new Schema(id, title, initial, states);
    }
    private void object(JsonNode node, String path) {
        if (node == null || !node.isObject()) fail(path, "ожидается объект");
    }
    private String name(JsonNode node, String path) {
        if (node == null || !node.isTextual() || node.asText().isEmpty()
                || !node.asText().equals(Text.trim(node.asText())))
            fail(path, "ожидается непустая строка без пробелов по краям");
        return node.asText();
    }
    private void fail(String path, String message) {
        throw new ApiException(422, "INVALID_SCHEMA", path + " — " + message, path);
    }
}
