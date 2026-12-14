package machine;

import java.util.Map;

// У каждого клиента свой экземпляр процесса и своя ссылка current.
public final class MachineProcess {
    private final String id;
    private final int version;
    private State current;

    public MachineProcess(String id, int version, State current) {
        this.id = id;
        this.version = version;
        this.current = current;
    }

    // GoF PROTOTYPE (Прототип): создаём новый процесс копированием шаблона.
    // Копия поверхностная: граф неизменяемый, его безопасно разделять.
    // current принадлежит каждому процессу отдельно. Cloneable не требуется.
    public synchronized MachineProcess copy(String newId) {
        return new MachineProcess(newId, version, current);
    }

    // synchronized защищает проверку, переход и снимок одной блокировкой.
    // Два события одного процесса выполняются по очереди;
    // разные процессы могут обрабатываться одновременно.
    public synchronized Result work(String event) {
        State target = current.next(event);
        if (target != null) current = target;
        return new Result(target != null, snapshot());
    }

    public synchronized Snapshot snapshot() {
        return new Snapshot(id, version, current.id(), Map.copyOf(current.targets()));
    }

    // Простые контейнеры данных для ответа клиенту.
    public record Snapshot(String id, int schemaVersion, String stateId,
                           Map<String, String> transitions) { }
    public record Result(boolean accepted, Snapshot process) { }
}
