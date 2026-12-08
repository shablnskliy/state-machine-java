// GoF Prototype. У версии есть готовый автомат-образец в начальном состоянии.
// Хаб создаёт клиента, запрашивая копию этого образца.
export class MachinePrototype {
    #template;
    constructor(revision) {
        this.#template = new StateMachine(revision);
    }
    clone() {
        return this.#template.clone();
    }
}
export class StateMachine {
    revision;
    #states;
    #currentId;
    #history = [];
    constructor(revision) {
        this.revision = revision;
        this.#states = new Map(revision.schema.states.map(state => [state.id, state]));
        this.#currentId = revision.schema.initial;
    }
    get current() {
        const current = this.#states.get(this.#currentId);
        if (!current)
            throw new Error(`Состояние «${this.#currentId}» отсутствует в схеме.`);
        return current;
    }
    get history() {
        return this.#history.slice();
    }
    // Копируем состояние существующего автомата и его журнал.
    // Схема и записи журнала неизменяемы, массив журнала у копии собственный.
    // У образца MachinePrototype журнал пуст, поэтому новые клиенты начинают с initial.
    clone() {
        const copy = new StateMachine(this.revision);
        copy.#currentId = this.#currentId;
        copy.#history = this.#history.slice();
        return copy;
    }
    // GoF Iterator через протокол генераторов JavaScript.
    // Каждый вызов создаёт независимый обход исходящих переходов текущего узла.
    *availableEvents() {
        yield* this.current.transitions;
    }
    dispatch(name, payloadText = '') {
        const event = name.trim();
        const from = this.#currentId;
        let target;
        for (const transition of this.availableEvents()) {
            if (transition.event !== event)
                continue;
            target = transition.target;
            break;
        }
        const rawPayload = payloadText.trim();
        const attempt = { event, from, rawPayload, at: new Date().toISOString() };
        // Имя проверяем раньше payload. Любое недоступное событие получает Illegal.
        if (target === undefined) {
            return this.#record({ ...attempt, status: 'illegal' });
        }
        if (rawPayload) {
            try {
                JSON.parse(rawPayload);
            }
            catch {
                return this.#record({ ...attempt, status: 'invalid-payload' });
            }
        }
        // Меняем состояние только после обеих проверок.
        this.#currentId = target;
        return this.#record({ ...attempt, status: 'accepted', to: target });
    }
    #record(attempt) {
        const entry = Object.freeze(attempt);
        this.#history.push(entry);
        return entry;
    }
}
//# sourceMappingURL=machine.js.map