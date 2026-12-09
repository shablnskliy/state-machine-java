package ru.college.statemachine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import ru.college.statemachine.api.ApiException;
import ru.college.statemachine.domain.StateMachine;
import ru.college.statemachine.domain.StranglerRouter;
import org.springframework.beans.factory.annotation.Autowired;
import java.time.*;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import static ru.college.statemachine.domain.Model.*;

@Service
public class SessionService {
    private static final class Client {
        final String owner;
        StateMachine machine;
        Instant touched;
        Client(String owner, StateMachine machine, Instant now) {
            this.owner = owner; this.machine = machine; touched = now;
        }
    }
    private final ConcurrentHashMap<String, Client> clients = new ConcurrentHashMap<>();
    private final RevisionRepository revisions;
    private final ObjectMapper json;
    private final Clock clock;
    private final Duration ttl;
    private final StranglerRouter router;
    public SessionService(RevisionRepository revisions, ObjectMapper json, Clock clock,
                          @Value("${machine.session-ttl:PT30M}") Duration ttl) {
        this(revisions, json, clock, ttl, "submit,approve");
    }
    @Autowired
    public SessionService(RevisionRepository revisions, ObjectMapper json, Clock clock,
                          @Value("${machine.session-ttl:PT30M}") Duration ttl,
                          @Value("${machine.migrated-events:submit,approve}") String migratedEvents) {
        router = new StranglerRouter(migratedEvents);
        this.revisions = revisions;
        this.json = json.copy().disable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
        this.clock = clock; this.ttl = ttl;
    }
    public Snapshot connect(String owner) {
        String id = UUID.randomUUID().toString();
        Client client = new Client(owner, revisions.newMachine(), clock.instant());
        Snapshot snapshot = client.machine.snapshot(id);
        clients.put(id, client);
        return snapshot;
    }
    public Snapshot read(String id, String owner) { return with(id, owner, c -> c.machine.snapshot(id)); }
    public Snapshot dispatch(String id, String owner, String event, String payload) {
        return with(id, owner, c -> {
            c.machine.dispatch(event, payload, json, clock, router);
            return c.machine.snapshot(id);
        });
    }
    public Snapshot reconnect(String id, String owner) {
        return with(id, owner, c -> {
            c.machine = revisions.newMachine();
            return c.machine.snapshot(id);
        });
    }
    /** Событие, reconnect и снимок сериализуются на одном клиенте. Разные клиенты независимы. */
    private Snapshot with(String id, String owner, Function<Client, Snapshot> operation) {
        Client client = clients.get(id);
        if (client == null) throw missing();
        synchronized (client) {
            if (!client.owner.equals(owner) || clients.get(id) != client) throw missing();
            if (expired(client)) { clients.remove(id, client); throw missing(); }
            client.touched = clock.instant();
            return operation.apply(client);
        }
    }
    private boolean expired(Client client) { return !client.touched.plus(ttl).isAfter(clock.instant()); }
    private ApiException missing() { return new ApiException(404, "SESSION_NOT_FOUND", "Сессия не найдена или истекла."); }
    @Scheduled(fixedDelay = 60000)
    public void cleanup() {
        clients.forEach((id, client) -> {
            synchronized (client) { if (expired(client)) clients.remove(id, client); }
        });
    }
}
