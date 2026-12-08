package ru.college.statemachine;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.*;
import ru.college.statemachine.domain.*;
import ru.college.statemachine.service.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class ApiIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired RevisionRepository revisions;
    @Autowired SessionService sessions;
    @Autowired SchemaValidator validator;
    ObjectNode v1, v2;
    MockHttpSession browser;
    @BeforeEach void setup() throws Exception {
        try (var a = getClass().getResourceAsStream("/examples/order-v1.json");
             var b = getClass().getResourceAsStream("/examples/order-v2.json")) {
            v1 = (ObjectNode) json.readTree(a); v2 = (ObjectNode) json.readTree(b);
        }
        revisions.publish(validator.validate(v1));
        browser = new MockHttpSession();
    }
    JsonNode body(MvcResult result) throws Exception { return json.readTree(result.getResponse().getContentAsByteArray()); }
    JsonNode connect() throws Exception {
        return body(mvc.perform(post("/api/v1/sessions").session(browser)
            .contentType("application/json").content("{}")).andExpect(status().isCreated()).andReturn());
    }
    JsonNode event(String id, String event, String payload) throws Exception {
        return body(mvc.perform(post("/api/v1/sessions/{id}/events", id).session(browser)
            .contentType("application/json").content(json.writeValueAsBytes(Map.of("event", event, "payloadText", payload))))
            .andExpect(status().isOk()).andReturn());
    }
    @Test void versionIsolationAndExplicitReconnect() throws Exception {
        JsonNode a = connect(), b = connect();
        String aId = a.path("id").asText(), bId = b.path("id").asText();
        event(aId, "submit", ""); event(aId, "approve", "");
        JsonNode published = body(mvc.perform(post("/api/v1/schemas").with(user("admin").roles("ADMIN"))
            .contentType("application/json").content(json.writeValueAsBytes(Map.of("schema", v2))))
            .andExpect(status().isCreated()).andReturn());
        JsonNode old = event(aId, "archive", "");
        assertThat(old.path("stateId").asText()).isEqualTo("approved");
        assertThat(old.path("revision").path("id")).isEqualTo(a.path("revision").path("id"));
        assertThat(old.path("history").get(2).path("status").asText()).isEqualTo("illegal");
        JsonNode c = connect();
        assertThat(c.path("revision")).isEqualTo(published);
        String cId = c.path("id").asText();
        event(cId, "submit", ""); event(cId, "approve", "");
        assertThat(event(cId, "archive", "").path("stateId").asText()).isEqualTo("archived");
        JsonNode reset = body(mvc.perform(post("/api/v1/sessions/{id}/reconnect", aId).session(browser)
            .contentType("application/json").content("{}")).andExpect(status().isOk()).andReturn());
        assertThat(reset.path("id").asText()).isEqualTo(aId);
        assertThat(reset.path("revision")).isEqualTo(published);
        assertThat(reset.path("stateId").asText()).isEqualTo("draft");
        assertThat(reset.path("history").size()).isZero();
        JsonNode untouched = body(mvc.perform(get("/api/v1/sessions/{id}", bId).session(browser)).andReturn());
        assertThat(untouched.path("stateId").asText()).isEqualTo("draft");
        assertThat(untouched.path("revision")).isEqualTo(b.path("revision"));
    }
    @Test void illegalHasPriorityOverBrokenPayloadAndDoesNotMoveState() throws Exception {
        String id = connect().path("id").asText();
        JsonNode illegal = event(id, " approve ", " { ");
        assertThat(illegal.path("history").get(0).path("status").asText()).isEqualTo("illegal");
        assertThat(illegal.path("history").get(0).has("to")).isFalse();
        JsonNode invalid = event(id, "submit", "{");
        assertThat(invalid.path("history").get(1).path("status").asText()).isEqualTo("invalid-payload");
        assertThat(invalid.path("stateId").asText()).isEqualTo("draft");
        JsonNode accepted = event(id, "\u00a0submit\ufeff", " true ");
        assertThat(accepted.path("stateId").asText()).isEqualTo("review");
        assertThat(accepted.path("history").get(2).path("rawPayload").asText()).isEqualTo("true");
        assertThat(accepted.path("history").get(2).path("at").asText()).endsWith("Z");
        assertThat(illegal.path("history").size()).isEqualTo(1);
    }
    @Test void acceptsAnyJsonValueAndRejectsTrailingTokens() throws Exception {
        for (String payload : List.of("null", "false", "42", "\"text\"", "[]", "{}", "{\"x\":1,\"x\":2}", "")) {
            String id = connect().path("id").asText();
            assertThat(event(id, "submit", payload).path("stateId").asText()).isEqualTo("review");
        }
        String id = connect().path("id").asText();
        assertThat(event(id, "submit", "{} {}").path("history").get(0).path("status").asText()).isEqualTo("invalid-payload");
    }
    @Test void invalidPublicationIs422AndDoesNotChangeActiveRevision() throws Exception {
        var previous = revisions.active();
        ((ObjectNode) v1.path("states").get(0).path("transitions").get(0)).put("target", "missing");
        mvc.perform(post("/api/v1/schemas").with(user("admin").roles("ADMIN"))
            .contentType("application/json").content(json.writeValueAsBytes(Map.of("schema", v1))))
            .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.error.path").value("states[0].transitions[0].target"));
        assertThat(revisions.active()).isEqualTo(previous);
    }
    @Test void publicationRequiresAdminAndRealLoginWorks() throws Exception {
        mvc.perform(get("/login")).andExpect(status().isOk())
            .andExpect(content().string(org.hamcrest.Matchers.containsString("name=\"_csrf\"")));
        mvc.perform(post("/api/v1/schemas").contentType("application/json")
            .content(json.writeValueAsBytes(Map.of("schema", v2))))
            .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
        mvc.perform(post("/api/v1/schemas").with(user("student").roles("USER"))
            .contentType("application/json").content(json.writeValueAsBytes(Map.of("schema", v2))))
            .andExpect(status().isForbidden());
        MvcResult login = mvc.perform(formLogin().user("admin").password("college-demo"))
            .andExpect(status().is3xxRedirection()).andReturn();
        mvc.perform(post("/api/v1/schemas").session((MockHttpSession) login.getRequest().getSession(false))
            .contentType("application/json").content(json.writeValueAsBytes(Map.of("schema", v2))))
            .andExpect(status().isCreated());
    }
    @Test void sessionBelongsToBrowser() throws Exception {
        String id = connect().path("id").asText();
        mvc.perform(get("/api/v1/sessions/{id}", id).session(new MockHttpSession()))
            .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("SESSION_NOT_FOUND"));
        mvc.perform(get("/api/v1/sessions/{id}", id).session(browser))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"));
    }
    @Test void reconnectResetsEvenOnSameRevision() throws Exception {
        String id = connect().path("id").asText(); event(id, "submit", "{}");
        mvc.perform(post("/api/v1/sessions/{id}/reconnect", id).session(browser)
            .contentType("application/json").content("{}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.stateId").value("draft"))
            .andExpect(jsonPath("$.history").isEmpty());
    }
    @Test void corsAndBodyValidation() throws Exception {
        mvc.perform(options("/api/v1/sessions").header("Origin", "http://127.0.0.1:5173")
            .header("Access-Control-Request-Method", "POST").header("Access-Control-Request-Headers", "Content-Type"))
            .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Credentials", "true"))
            .andExpect(header().string("Access-Control-Allow-Origin", "http://127.0.0.1:5173"));
        mvc.perform(post("/api/v1/sessions").header("Origin", "https://evil.example")
            .contentType("application/json").content("{}"))
            .andExpect(status().isForbidden());
        for (String raw : List.of("{", "{} {}")) {
            mvc.perform(post("/api/v1/sessions").contentType("application/json").content(raw))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_JSON"));
        }
        mvc.perform(post("/api/v1/sessions").contentType("application/json").content("[]"))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/sessions").contentType("text/plain").content("{}"))
            .andExpect(status().isUnsupportedMediaType());
    }
    @Test void concurrentPublicationsReceiveDistinctSequentialNumbers() throws Exception {
        long start = revisions.active().number();
        var schema = validator.validate(v1);
        try (var pool = Executors.newFixedThreadPool(8)) {
            List<Callable<Long>> tasks = new ArrayList<>();
            for (int i = 0; i < 40; i++) tasks.add(() -> revisions.publish(schema).number());
            List<Long> numbers = new ArrayList<>();
            for (var future : pool.invokeAll(tasks)) numbers.add(future.get());
            Collections.sort(numbers);
            assertThat(numbers).containsExactlyElementsOf(java.util.stream.LongStream.rangeClosed(start + 1, start + 40).boxed().toList());
        }
    }
    @Test void concurrentEventsReturnTheirOwnImmutableSnapshot() throws Exception {
        ObjectNode loop = (ObjectNode) json.readTree("""
            {"id":"loop","title":"Loop","initial":"a","states":[{"id":"a","label":"A","transitions":[{"event":"tick","target":"a"}]}]}
            """);
        revisions.publish(validator.validate(loop));
        String id = sessions.connect("owner").id();
        try (var pool = Executors.newFixedThreadPool(8)) {
            List<Callable<Model.Snapshot>> tasks = new ArrayList<>();
            for (int i = 0; i < 60; i++) {
                String payload = "{\"n\":" + i + "}";
                tasks.add(() -> {
                    var result = sessions.dispatch(id, "owner", "tick", payload);
                    assertThat(result.history().getLast().rawPayload()).isEqualTo(payload);
                    return result;
                });
            }
            Set<Integer> sizes = new HashSet<>();
            for (var future : pool.invokeAll(tasks)) sizes.add(future.get().history().size());
            assertThat(sizes).hasSize(60).contains(1, 60);
        }
        assertThat(sessions.read(id, "owner").history()).hasSize(60);
    }
    @Test void prototypeCopyAndIteratorDoNotShareMutableState() {
        var original = new StateMachine(revisions.active());
        Iterator<Model.Transition> before = original.iterator();
        var copy = original.copy();
        copy.dispatch("submit", "", json, Clock.systemUTC());
        assertThat(original.snapshot("a").stateId()).isEqualTo("draft");
        assertThat(original.snapshot("a").history()).isEmpty();
        assertThat(copy.snapshot("b").stateId()).isEqualTo("review");
        assertThat(before.next().event()).isEqualTo("submit");
        assertThatThrownBy(before::remove).isInstanceOf(UnsupportedOperationException.class);
    }
    @Test void expiresInactiveSessionUsingServerClock() {
        class MutableClock extends Clock {
            Instant now = Instant.parse("2026-01-01T00:00:00Z");
            public ZoneId getZone() { return ZoneOffset.UTC; }
            public Clock withZone(ZoneId zone) { return this; }
            public Instant instant() { return now; }
        }
        var clock = new MutableClock();
        var local = new SessionService(revisions, json, clock, Duration.ofMinutes(30));
        String id = local.connect("owner").id();
        clock.now = clock.now.plusSeconds(1800);
        assertThatThrownBy(() -> local.read(id, "owner")).isInstanceOf(ru.college.statemachine.api.ApiException.class)
            .hasMessageContaining("истекла");
        local.cleanup();
    }
    @Test void validatorRejectsAmbiguousAndIncompleteSchemas() {
        List<ObjectNode> invalid = new ArrayList<>();
        ObjectNode missingInitial = v1.deepCopy(); missingInitial.put("initial", "missing"); invalid.add(missingInitial);
        ObjectNode whitespace = v1.deepCopy(); whitespace.put("id", " x "); invalid.add(whitespace);
        ObjectNode duplicateState = v1.deepCopy();
        ((com.fasterxml.jackson.databind.node.ArrayNode) duplicateState.get("states"))
            .add(duplicateState.get("states").get(0).deepCopy()); invalid.add(duplicateState);
        ObjectNode duplicateEvent = v1.deepCopy();
        var transitions = (com.fasterxml.jackson.databind.node.ArrayNode) duplicateEvent.get("states").get(0).get("transitions");
        transitions.add(transitions.get(0).deepCopy()); invalid.add(duplicateEvent);
        ObjectNode missingTransitions = v1.deepCopy();
        ((ObjectNode) missingTransitions.get("states").get(0)).remove("transitions"); invalid.add(missingTransitions);
        for (ObjectNode schema : invalid) {
            assertThatThrownBy(() -> validator.validate(schema)).isInstanceOf(ru.college.statemachine.api.ApiException.class);
        }
    }
}
