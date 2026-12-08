package ru.college.statemachine.domain;

import ru.college.statemachine.domain.Model.Revision;

/** Образец никогда не исполняет события и всегда остаётся в initial. */
public final class MachinePrototype {
    private final StateMachine template;
    public MachinePrototype(Revision revision) { template = new StateMachine(revision); }
    public StateMachine copy() { return template.copy(); }
}
