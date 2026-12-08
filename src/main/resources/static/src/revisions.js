import { MachinePrototype } from './machine.js';
import { validateSchema } from './schema.js';
// Сохраняем старый ключ, чтобы браузер прочитал опубликованные версии предыдущей сборки.
export const REVISION_KEY = 'state-lab.active-revision.v1';
class InvalidStoredRevision extends Error {
}
export class RevisionRepository {
    seed;
    #storage;
    #lock;
    #makeId;
    constructor({ storage, lock, makeId, seed }) {
        this.#storage = storage;
        this.#lock = lock;
        this.#makeId = makeId;
        this.seed = Object.freeze({ id: 'initial', number: 1, schema: validateSchema(seed) });
    }
    read() {
        const stored = this.#storage.getItem(REVISION_KEY);
        if (stored === null)
            return this.seed;
        try {
            const { id, number, schema } = JSON.parse(stored);
            if (typeof id !== 'string' || !id || typeof number !== 'number' || !Number.isSafeInteger(number) || number < 2) {
                throw new Error('Некорректный идентификатор или номер версии.');
            }
            return Object.freeze({ id, number, schema: validateSchema(schema) });
        }
        catch (error) {
            throw new InvalidStoredRevision('Сохранённая схема повреждена. Опубликуйте корректную схему.', {
                cause: error,
            });
        }
    }
    async publish(input) {
        const schema = validateSchema(input);
        // Чтение номера и запись идут под одной блокировкой, общей для вкладок этого адреса.
        return this.#lock(() => {
            let previous;
            try {
                previous = this.read();
            }
            catch (error) {
                if (!(error instanceof InvalidStoredRevision))
                    throw error;
                previous = this.seed;
            }
            const number = previous.number + 1;
            if (!Number.isSafeInteger(number))
                throw new Error('Достигнут предел номеров версий.');
            const revision = Object.freeze({ id: this.#makeId(), number, schema });
            this.#storage.setItem(REVISION_KEY, JSON.stringify(revision));
            return revision;
        });
    }
}
export class ConnectionHub {
    #prototype;
    #active;
    #clients = new Map();
    #lastClientId = 0;
    constructor(revision) {
        this.#active = revision;
        this.#prototype = new MachinePrototype(revision);
    }
    get active() {
        return this.#active;
    }
    get clients() {
        return [...this.#clients.values()];
    }
    // Поэтапная замена схемы (в задании — «душитель»).
    // Новые подключения клонируют новый образец, старые экземпляры сохраняют свою ревизию.
    activate(revision) {
        if (this.#active.id === revision.id)
            return;
        this.#active = revision;
        this.#prototype = new MachinePrototype(revision);
    }
    connect() {
        const client = Object.freeze({ id: ++this.#lastClientId, machine: this.#prototype.clone() });
        this.#clients.set(client.id, client);
        return client;
    }
    // Ручное переподключение заменяет только выбранный экземпляр, сохраняя номер клиента.
    reconnect(id) {
        if (!this.#clients.has(id))
            throw new Error('Клиент отключён.');
        const client = Object.freeze({ id, machine: this.#prototype.clone() });
        this.#clients.set(id, client);
        return client;
    }
}
//# sourceMappingURL=revisions.js.map