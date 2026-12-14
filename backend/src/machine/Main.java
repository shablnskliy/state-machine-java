package machine;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.concurrent.Executors;

// Точка входа: HTTP-сервер стандартной Java. Spring и Maven не нужны.
public final class Main {
    public static void main(String[] args) throws IOException {
        // Запуск из корня проекта; второй аргумент позволяет выбрать порт.
        Path root = Path.of(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize();
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 8080;
        String source = Files.readString(root.resolve("statemachine/schemas/schema-1.txt"));
        MachineService service = new MachineService(source);
        String host = args.length > 2 ? args[2] : "127.0.0.1";
        HttpServer server = HttpServer.create(new InetSocketAddress(host, port), 0);
        server.setExecutor(Executors.newFixedThreadPool(8)); // До 8 HTTP-запросов одновременно.
        server.createContext("/api/", exchange -> api(exchange, service));
        server.createContext("/", exchange -> staticFile(exchange, root.resolve("statemachine/dist")));
        server.start();
        System.out.println("Open http://" + host + ":" + port + "  (Ctrl+C to stop)");
    }

    private static void api(HttpExchange exchange, MachineService service) throws IOException {
        try {
            if (!exchange.getRequestMethod().equals("POST")) {
                exchange.getResponseHeaders().set("Allow", "POST");
                reply(exchange, 405, "{\"message\":\"Используйте POST.\"}");
                return;
            }
            String path = exchange.getRequestURI().getPath();
            if (path.equals("/api/processes")) {
                reply(exchange, 201, Json.snapshot(service.start()));
            } else if (path.equals("/api/schema")) {
                String source = field(exchange, "source");
                int version = service.reloadSchema(source);
                reply(exchange, 200, "{\"schemaVersion\":" + version + "}");
            } else if (path.matches("/api/processes/[^/]+/events")) {
                String id = path.split("/")[3];
                MachineProcess.Result result = service.work(id, field(exchange, "event"));
                reply(exchange, 200, "{\"accepted\":" + result.accepted()
                    + ",\"process\":" + Json.snapshot(result.process()) + "}");
            } else {
                reply(exchange, 404, "{\"message\":\"Маршрут не найден.\"}");
            }
        } catch (IllegalArgumentException error) {
            reply(exchange, 400, "{\"message\":" + Json.quote(error.getMessage()) + "}");
        } catch (NoSuchElementException error) {
            reply(exchange, 404, "{\"message\":" + Json.quote(error.getMessage()) + "}");
        } finally {
            exchange.close();
        }
    }

    private static String field(HttpExchange exchange, String name) throws IOException {
        byte[] bytes = exchange.getRequestBody().readNBytes(1_000_001);
        if (bytes.length > 1_000_000) throw new IllegalArgumentException("Слишком большой запрос.");
        Map<String, String> data = Json.read(new String(bytes, StandardCharsets.UTF_8));
        String value = data.get(name);
        if (value == null) throw new IllegalArgumentException("Нет поля: " + name);
        return value;
    }

    private static void reply(HttpExchange exchange, int status, String body) throws IOException {
        send(exchange, status, "application/json; charset=utf-8", body.getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange exchange, int status, String type, byte[] bytes) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    // Этот же сервер раздаёт фронтенд: браузеру не требуется настройка CORS.
    private static void staticFile(HttpExchange exchange, Path directory) throws IOException {
        try {
            String path = exchange.getRequestURI().getPath();
            Path file = directory.resolve(path.equals("/") ? "index.html" : path.substring(1)).normalize();
            if (!file.startsWith(directory) || !Files.isRegularFile(file)) {
                reply(exchange, 404, "{\"message\":\"Файл не найден. Сначала соберите фронтенд.\"}");
                return;
            }
            String type = file.toString().endsWith(".html") ? "text/html; charset=utf-8"
                : file.toString().endsWith(".js") ? "text/javascript; charset=utf-8"
                : file.toString().endsWith(".css") ? "text/css; charset=utf-8" : "application/octet-stream";
            send(exchange, 200, type, Files.readAllBytes(file));
        } finally {
            exchange.close();
        }
    }
}
