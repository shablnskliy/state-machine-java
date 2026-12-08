package ru.college.statemachine.api;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import ru.college.statemachine.domain.SchemaValidator;
import ru.college.statemachine.service.*;
import java.util.Map;
import java.util.UUID;
import static ru.college.statemachine.domain.Model.*;

@RestController
public class MachineController {
    private final RevisionRepository revisions;
    private final SessionService sessions;
    private final SchemaValidator validator;
    public MachineController(RevisionRepository revisions, SessionService sessions, SchemaValidator validator) {
        this.revisions = revisions; this.sessions = sessions; this.validator = validator;
    }
    @GetMapping("/config.json") public Map<String, String> config() { return Map.of("apiBaseUrl", "/api/v1"); }
    @GetMapping("/api/v1/schemas/active") public Revision active() { return revisions.active(); }
    @PostMapping(value = "/api/v1/schemas", consumes = "application/json")
    @ResponseStatus(HttpStatus.CREATED)
    public Revision publish(@RequestBody JsonNode body) {
        object(body);
        if (!body.has("schema")) throw bad("Передайте поле schema.");
        return revisions.publish(validator.validate(body.get("schema")));
    }
    @PostMapping(value = "/api/v1/sessions", consumes = "application/json")
    @ResponseStatus(HttpStatus.CREATED)
    public Snapshot connect(@RequestBody JsonNode body, HttpSession session) {
        empty(body); return sessions.connect(owner(session));
    }
    @GetMapping("/api/v1/sessions/{id}") public Snapshot read(@PathVariable String id, HttpSession session) {
        return sessions.read(id, owner(session));
    }
    @PostMapping(value = "/api/v1/sessions/{id}/events", consumes = "application/json")
    public Snapshot dispatch(@PathVariable String id, @RequestBody JsonNode body, HttpSession session) {
        object(body);
        if (!body.path("event").isTextual() || !body.path("payloadText").isTextual())
            throw bad("Поля event и payloadText должны быть строками.");
        return sessions.dispatch(id, owner(session), body.get("event").asText(), body.get("payloadText").asText());
    }
    @PostMapping(value = "/api/v1/sessions/{id}/reconnect", consumes = "application/json")
    public Snapshot reconnect(@PathVariable String id, @RequestBody JsonNode body, HttpSession session) {
        empty(body); return sessions.reconnect(id, owner(session));
    }
    private String owner(HttpSession session) {
        synchronized (session) {
            String owner = (String) session.getAttribute("machine-owner");
            if (owner == null) { owner = UUID.randomUUID().toString(); session.setAttribute("machine-owner", owner); }
            return owner;
        }
    }
    private void object(JsonNode body) { if (!body.isObject()) throw bad("Ожидается объект JSON."); }
    private void empty(JsonNode body) { object(body); if (!body.isEmpty()) throw bad("Ожидается пустой объект JSON."); }
    private ApiException bad(String message) { return new ApiException(400, "INVALID_BODY", message); }
}
