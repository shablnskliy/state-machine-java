package machine;

import java.util.concurrent.ConcurrentHashMap;

// Исполнитель обслуживает ровно одну версию схемы.
public final class SchemaExecutor {
    private final int version;
    private final MachineProcess prototype;
    private final ConcurrentHashMap<String, MachineProcess> processes = new ConcurrentHashMap<>();

    public SchemaExecutor(int version, Schema schema) {
        this.version = version;
        prototype = new MachineProcess("template", version, schema.initial());
    }

    public MachineProcess.Snapshot start(String id) {
        MachineProcess process = prototype.copy(id);
        processes.put(id, process);
        return process.snapshot();
    }

    public MachineProcess.Result work(String id, String event) {
        MachineProcess process = processes.get(id);
        if (process == null) throw new IllegalArgumentException("Процесс не найден.");
        // Метод исполнителя передаёт инстанс процесса и событие в обработку.
        return work(process, event);
    }

    public MachineProcess.Result work(MachineProcess process, String event) {
        return process.work(event);
    }

    public int version() { return version; }
}
