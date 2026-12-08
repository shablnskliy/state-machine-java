package ru.college.statemachine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import ru.college.statemachine.domain.*;
import java.io.IOException;
import java.util.UUID;
import static ru.college.statemachine.domain.Model.*;

@Component
public class RevisionRepository {
    private Revision active;
    private MachinePrototype prototype;
    public RevisionRepository(ObjectMapper json, SchemaValidator validator) throws IOException {
        try (var input = new ClassPathResource("examples/order-v1.json").getInputStream()) {
            publish(validator.validate(json.readTree(input)));
        }
    }
    /** Номер и активный прототип публикуются одним атомарным действием. */
    public synchronized Revision publish(Schema schema) {
        long number = active == null ? 1 : active.number() + 1;
        if (number > 9_007_199_254_740_991L) throw new IllegalStateException("Исчерпаны номера версий");
        Revision next = new Revision(UUID.randomUUID().toString(), number, schema);
        MachinePrototype nextPrototype = new MachinePrototype(next);
        active = next;
        prototype = nextPrototype;
        return next;
    }
    public synchronized Revision active() { return active; }
    public synchronized StateMachine newMachine() { return prototype.copy(); }
}
