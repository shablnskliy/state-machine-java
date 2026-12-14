package machine;

import java.util.HashMap;

// Одна версия графа. Схема создаётся целиком до публикации другим потокам.
public final class Schema {
    private final HashMap<String, State> states = new HashMap<>();
    private final State initial;

    public Schema(String source) {
        State first = null;
        String[] lines = source.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) continue;
            String[] parts = line.split(":", -1);
            if (parts.length != 3) throw invalidLine(i);
            String from = parts[0].trim();
            String event = parts[1].trim();
            String to = parts[2].trim();
            if (from.isEmpty() || event.isEmpty() || to.isEmpty()) throw invalidLine(i);
            State state = states.computeIfAbsent(from, State::new);
            State target = states.computeIfAbsent(to, State::new);
            state.addTransition(event, target);
            if (first == null) first = state;
        }
        if (first == null) throw new IllegalArgumentException("Схема пустая.");
        initial = first;
    }

    private IllegalArgumentException invalidLine(int index) {
        return new IllegalArgumentException("Строка " + (index + 1) + ": ожидается источник:событие:таргет.");
    }

    public State initial() { return initial; }
}
