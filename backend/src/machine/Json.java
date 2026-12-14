package machine;

import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

// Вспомогательный HTTP-код. К паттернам и машине состояний не относится.
// Без библиотек: наш API принимает только JSON-объекты со строковыми полями.
// Этот маленький парсер намеренно не поддерживает массивы/вложенные объекты.
final class Json {
    static Map<String, String> read(String text) {
        return new Reader(text).object();
    }

    static String quote(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 32) out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        return out.append('"').toString();
    }

    static String snapshot(MachineProcess.Snapshot p) {
        String transitions = p.transitions().entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .map(e -> "{\"event\":" + quote(e.getKey()) + ",\"target\":" + quote(e.getValue()) + "}")
            .collect(Collectors.joining(","));
        return "{\"id\":" + quote(p.id()) + ",\"schemaVersion\":" + p.schemaVersion()
            + ",\"stateId\":" + quote(p.stateId()) + ",\"transitions\":[" + transitions + "]}";
    }

    // Указатель pos движется по входной строке: объект -> ключ -> значение.
    private static final class Reader {
        private final String text;
        private int pos;
        Reader(String text) { this.text = text; }

        Map<String, String> object() {
            Map<String, String> result = new HashMap<>();
            expect('{');
            if (!take('}')) {
                do {
                    String key = string();
                    expect(':');
                    String value = string();
                    if (result.putIfAbsent(key, value) != null) throw invalid();
                } while (take(','));
                expect('}');
            }
            spaces();
            if (pos != text.length()) throw invalid();
            return result;
        }

        String string() {
            expect('"');
            StringBuilder result = new StringBuilder();
            while (pos < text.length()) {
                char c = text.charAt(pos++);
                if (c == '"') return result.toString();
                if (c < 32) throw invalid();
                if (c == '\\') {
                    if (pos == text.length()) throw invalid();
                    char escaped = text.charAt(pos++);
                    switch (escaped) {
                        case '"', '\\', '/' -> c = escaped;
                        case 'n' -> c = '\n';
                        case 'r' -> c = '\r';
                        case 't' -> c = '\t';
                        case 'b' -> c = '\b';
                        case 'f' -> c = '\f';
                        case 'u' -> {
                            if (pos + 4 > text.length()) throw invalid();
                            int code = 0;
                            for (int i = 0; i < 4; i++) {
                                int digit = Character.digit(text.charAt(pos++), 16);
                                if (digit < 0) throw invalid();
                                code = code * 16 + digit;
                            }
                            c = (char) code;
                        }
                        default -> throw invalid();
                    }
                }
                result.append(c);
            }
            throw invalid();
        }

        void spaces() {
            while (pos < text.length() && " \n\r\t".indexOf(text.charAt(pos)) >= 0) pos++;
        }
        boolean take(char c) {
            spaces();
            if (pos < text.length() && text.charAt(pos) == c) { pos++; return true; }
            return false;
        }
        void expect(char c) { if (!take(c)) throw invalid(); }
        IllegalArgumentException invalid() {
            return new IllegalArgumentException("Ожидается JSON-объект со строковыми полями.");
        }
    }
}
