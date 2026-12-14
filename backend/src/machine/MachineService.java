package machine;

import java.util.NoSuchElementException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

// GoF FACADE (Фасад): HTTP-слой знает только start/work/reloadSchema,
// а создание графа, прототипы и выбор исполнителя скрыты за этим классом.
public final class MachineService {
    private volatile SchemaExecutor active;
    private final AtomicLong ids = new AtomicLong();
    private final ConcurrentHashMap<String, SchemaExecutor> routes = new ConcurrentHashMap<>();

    public MachineService(String source) {
        active = new SchemaExecutor(1, new Schema(source));
    }

    public MachineProcess.Snapshot start() {
        // Одно чтение volatile фиксирует версию для всего создания процесса.
        // Если start совпал с reload, он возьмёт либо старую, либо новую версию.
        SchemaExecutor executor = active;
        String id = "p-" + ids.incrementAndGet();
        MachineProcess.Snapshot result = executor.start(id);
        routes.put(id, executor);
        return result;
    }

    public MachineProcess.Result work(String id, String event) {
        if (event == null || event.isBlank()) {
            throw new IllegalArgumentException("Введите событие.");
        }
        SchemaExecutor executor = routes.get(id);
        if (executor == null) throw new NoSuchElementException("Процесс не найден: " + id);
        return executor.work(id, event);
    }

    // STRANGLER FIG (Душитель), архитектурный паттерн, отдельно от GoF.
    // Новые запуски идут в active. Старые routes по-прежнему ведут к старому
    // исполнителю. Мы не меняем схемы и состояния существующих процессов.
    // synchronized упорядочивает одновременные загрузки и номера версий.
    public synchronized int reloadSchema(String source) {
        Schema schema = new Schema(source); // При ошибке active не изменится.
        SchemaExecutor next = new SchemaExecutor(active.version() + 1, schema);
        active = next; // Атомарно публикуем полностью готовую версию.
        return next.version();
    }
}
