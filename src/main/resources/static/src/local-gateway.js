import { ConnectionHub, RevisionRepository } from './revisions.js';
import { errorMessage } from './schema.js';
export class SessionNotFoundError extends Error {
    constructor() {
        super('Клиент отключён.');
    }
}
// GoF Adapter (объектный адаптер).
// Преобразует синхронные объекты ConnectionHub/StateMachine и числовые ID
// в асинхронный MachineGateway со строковым ID и DTO SessionSnapshot.
export class LocalGateway {
    repository;
    #hub;
    startupWarning;
    constructor(repository) {
        this.repository = repository;
        let revision = repository.seed;
        try {
            revision = repository.read();
        }
        catch (error) {
            this.startupWarning = errorMessage(error);
        }
        this.#hub = new ConnectionHub(revision);
    }
    // Первый клиент может работать со встроенной схемой даже при повреждении хранилища.
    start() {
        return this.#snapshot(this.#hub.connect());
    }
    async readActive() {
        return this.repository.read();
    }
    publish(schema) {
        return this.repository.publish(schema);
    }
    async connect() {
        this.#hub.activate(this.repository.read());
        return this.#snapshot(this.#hub.connect());
    }
    async readSession(id) {
        return this.#snapshot(this.#client(id));
    }
    async reconnect(id) {
        const client = this.#client(id);
        this.#hub.activate(this.repository.read());
        return this.#snapshot(this.#hub.reconnect(client.id));
    }
    async dispatch(id, name, payloadText) {
        const client = this.#client(id);
        const result = client.machine.dispatch(name, payloadText);
        return { session: this.#snapshot(client), result };
    }
    #client(id) {
        const client = this.#hub.clients.find(candidate => String(candidate.id) === id);
        if (!client)
            throw new SessionNotFoundError();
        return client;
    }
    // Место адаптации доменного объекта Client к данным для интерфейса.
    #snapshot({ id, machine }) {
        return {
            id: String(id),
            revision: machine.revision,
            stateId: machine.current.id,
            history: machine.history,
        };
    }
}
//# sourceMappingURL=local-gateway.js.map