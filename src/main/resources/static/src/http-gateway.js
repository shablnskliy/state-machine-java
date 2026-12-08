import { validateSchema } from './schema.js';
function record(value) {
    if (value === null || typeof value !== 'object' || Array.isArray(value)) {
        throw new Error('Ожидался JSON-объект.');
    }
    return value;
}
function string(value) {
    if (typeof value !== 'string')
        throw new Error('Ожидалась строка.');
    return value;
}
function revisionFrom(value) {
    const { id, number, schema } = record(value);
    if (typeof id !== 'string' || !id || typeof number !== 'number' || !Number.isSafeInteger(number) || number < 1) {
        throw new Error('Некорректные реквизиты версии схемы.');
    }
    return { id, number, schema: validateSchema(schema) };
}
function eventFrom(value, states) {
    const { status, event, from, to, rawPayload, at } = record(value);
    const attempt = { event: string(event), from: string(from), rawPayload: string(rawPayload), at: string(at) };
    if (!states.has(attempt.from) || !Number.isFinite(Date.parse(attempt.at))) {
        throw new Error('Некорректное исходное состояние или время события.');
    }
    if (status === 'accepted' && typeof to === 'string' && states.has(to))
        return { ...attempt, status, to };
    if ((status === 'illegal' || status === 'invalid-payload') && to === undefined)
        return { ...attempt, status };
    throw new Error('Некорректный результат события.');
}
function sessionFrom(value) {
    const { id, revision, stateId, history } = record(value);
    const sessionId = string(id);
    if (!/^[A-Za-z0-9_-]{1,128}$/.test(sessionId))
        throw new Error('Некорректный ID сессии.');
    const snapshot = revisionFrom(revision);
    const states = new Set(snapshot.schema.states.map(state => state.id));
    if (typeof stateId !== 'string' || !states.has(stateId) || !Array.isArray(history)) {
        throw new Error('Некорректное состояние или журнал сессии.');
    }
    return { id: sessionId, revision: snapshot, stateId, history: history.map(entry => eventFrom(entry, states)) };
}
function initialSession(session) {
    if (session.history.length || session.stateId !== session.revision.schema.initial) {
        throw new Error('Новая сессия должна начаться с начального состояния и пустого журнала.');
    }
    return session;
}
export class MachineApiError extends Error {
    status;
    constructor(message, status) {
        super(message);
        this.status = status;
    }
    get uncertain() {
        return this.status === undefined || this.status === 408 || this.status >= 500;
    }
}
// Адаптер HTTP API к тому же MachineGateway.
// Внешние JSON-ответы проходят проверку перед передачей интерфейсу.
export class HttpMachineGateway {
    request;
    #root;
    constructor(base, request = globalThis.fetch.bind(globalThis)) {
        this.request = request;
        const url = new URL(base);
        if (!['http:', 'https:'].includes(url.protocol) || url.username || url.password || url.search || url.hash) {
            throw new Error('Укажите HTTP(S)-адрес API без логина, пароля, параметров и фрагмента.');
        }
        this.#root = url.href.replace(/\/+$/, '');
    }
    readActive() {
        return this.#fetch('/schemas/active', 200, revisionFrom);
    }
    publish(schema) {
        return this.#fetch('/schemas', 201, revisionFrom, { schema });
    }
    connect() {
        return this.#fetch('/sessions', 201, value => initialSession(sessionFrom(value)), {});
    }
    readSession(id) {
        return this.#fetch(this.#sessionPath(id), 200, value => this.#forSession(id, value));
    }
    reconnect(id) {
        return this.#fetch(`${this.#sessionPath(id)}/reconnect`, 200, value => initialSession(this.#forSession(id, value)), {});
    }
    dispatch(id, name, payloadText) {
        // Передаём исходный текст. Порядок проверки события и payload определяет сервер.
        return this.#fetch(`${this.#sessionPath(id)}/events`, 200, value => {
            const session = this.#forSession(id, value);
            const result = session.history.at(-1);
            if (!result || result.event !== name.trim() || result.rawPayload !== payloadText.trim()
                || session.stateId !== (result.status === 'accepted' ? result.to : result.from)) {
                throw new Error('Ответ не содержит результат отправленного события.');
            }
            return { session, result };
        }, { event: name, payloadText });
    }
    #sessionPath(id) {
        return `/sessions/${encodeURIComponent(id)}`;
    }
    #forSession(id, value) {
        const session = sessionFrom(value);
        if (session.id !== id)
            throw new Error('API вернул другую сессию.');
        return session;
    }
    async #fetch(path, expected, decode, body) {
        const method = body === undefined ? 'GET' : 'POST';
        let response;
        let value;
        try {
            response = await this.request(`${this.#root}${path}`, {
                method,
                headers: body ? { Accept: 'application/json', 'Content-Type': 'application/json' } : { Accept: 'application/json' },
                body: body === undefined ? undefined : JSON.stringify(body),
                credentials: 'include',
                cache: 'no-store',
                signal: AbortSignal.timeout(10_000),
            });
            value = await response.json().catch(() => undefined);
        }
        catch {
            throw new MachineApiError('Нет ответа от API. Проверьте подключение и настройки сервера.');
        }
        if (!response.ok) {
            const error = value && typeof value === 'object' ? Reflect.get(value, 'error') : undefined;
            const message = error && typeof error === 'object' ? Reflect.get(error, 'message') : undefined;
            throw new MachineApiError(typeof message === 'string' && message ? message : `Ошибка API (HTTP ${response.status}).`, response.status);
        }
        try {
            if (response.status !== expected)
                throw new Error(`Ожидается HTTP ${expected}, получен ${response.status}.`);
            return decode(value);
        }
        catch (error) {
            const detail = error instanceof Error ? error.message : String(error);
            throw new MachineApiError(`Некорректный ответ API на ${method} ${path}. ${detail}`);
        }
    }
}
//# sourceMappingURL=http-gateway.js.map