package machine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// Запускается обычной Java, без JUnit и скачивания зависимостей.
public final class MachineTest {
    private static final String FIRST = "1:login:2\n2:show:2\n2:logout:1";
    private static final String SECOND = "1:login:3\n2:show:3\n2:logout:1\n3:show:3\n3:input:2\n3:logout:1";

    public static void main(String[] args) throws Exception {
        MachineService service = new MachineService(FIRST);
        var old = service.start();
        var independent = service.start();
        check(!service.work(old.id(), "wrong").accepted(), "Unknown event must be rejected");
        check(service.work(old.id(), "login").process().stateId().equals("2"), "Transition 1 -> 2");
        check(service.work(independent.id(), "wrong").process().stateId().equals("1"), "Independent copies");
        check(service.reloadSchema(SECOND) == 2, "Version increases");
        check(service.work(old.id(), "show").process().stateId().equals("2"), "Old process keeps old graph");
        var fresh = service.start();
        check(fresh.schemaVersion() == 2, "New process gets new version");
        check(service.work(fresh.id(), "login").process().stateId().equals("3"), "New graph 1 -> 3");
        check(service.work(fresh.id(), "input").process().stateId().equals("2"), "New graph 3 -> 2");

        for (String invalid : List.of("", "1:login", "1::2", "1:a:2\n1:a:3")) {
            try { service.reloadSchema(invalid); throw new AssertionError("Invalid schema accepted"); }
            catch (IllegalArgumentException expected) { }
        }
        check(service.start().schemaVersion() == 2, "Failed reload preserves active version");
        var terminal = new MachineService("start:finish:end");
        var t = terminal.start();
        check(terminal.work(t.id(), "finish").process().transitions().isEmpty(), "Terminal state");

        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            // 1000 одновременных переключений: потеря перехода изменит итог.
            var toggle = new MachineService("1:flip:2\n2:flip:1");
            var p = toggle.start();
            List<Callable<Boolean>> events = new ArrayList<>();
            for (int i = 0; i < 1000; i++) events.add(() -> toggle.work(p.id(), "flip").accepted());
            for (var result : pool.invokeAll(events)) check(result.get(), "Concurrent event rejected");
            check(toggle.work(p.id(), "wrong").process().stateId().equals("1"), "Atomic transitions");

            // Создание процессов параллельно с перезагрузками.
            List<Callable<MachineProcess.Snapshot>> jobs = new ArrayList<>();
            for (int i = 0; i < 100; i++) {
                jobs.add(service::start);
                if (i % 5 == 0) jobs.add(() -> { service.reloadSchema(SECOND); return service.start(); });
            }
            HashSet<String> ids = new HashSet<>();
            for (var result : pool.invokeAll(jobs)) {
                var p2 = result.get();
                check(ids.add(p2.id()), "IDs must be unique");
                check(p2.stateId().equals("1"), "Copy must start at initial state");
                check(service.work(p2.id(), "login").process().stateId().equals("3"), "Stable routing");
            }
            check(service.start().schemaVersion() == 22, "Parallel reload versions");
            check(service.work(old.id(), "show").process().schemaVersion() == 1, "Old route survives all reloads");
        } finally { pool.shutdownNow(); }

        check(Json.read("{\"event\":\"lo\\u0067in\"}").get("event").equals("login"), "JSON unicode");
        String text = "Кавычки \" и \\ и \n";
        check(Json.read("{\"source\":" + Json.quote(text) + "}").get("source").equals(text), "JSON escapes");
        for (String invalid : List.of("{\"event\":2}", "{\"event\":\"x\",}", "{} garbage", "{\"event\":\"a\",\"event\":\"b\"}")) {
            try { Json.read(invalid); throw new AssertionError("Invalid JSON accepted"); }
            catch (IllegalArgumentException expected) { }
        }
        System.out.println("PASS: transitions, copies, versions, invalid schemas, concurrency and JSON");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
