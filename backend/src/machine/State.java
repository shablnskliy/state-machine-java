package machine;

import java.util.HashMap;
import java.util.Map;

// GoF STATE (Состояние): процесс передаёт обработку события текущему State.
// Поведение каждого состояния задаётся его таблицей переходов из файла.
// После загрузки схемы таблицы больше не изменяются.
public final class State {
    private final String id;
    private final HashMap<String, State> transitions = new HashMap<>();

    State(String id) { this.id = id; }

    void addTransition(String event, State target) {
        if (transitions.putIfAbsent(event, target) != null) {
            throw new IllegalArgumentException("Повтор события: " + id + ":" + event);
        }
    }

    // null означает, что текущее состояние не поддерживает событие.
    public State next(String event) { return transitions.get(event); }
    public String id() { return id; }

    public Map<String, String> targets() {
        Map<String, String> result = new HashMap<>();
        transitions.forEach((event, target) -> result.put(event, target.id));
        return result;
    }
}
