package ru.college.statemachine.domain;

public final class Text {
    private Text() {}
    /** Пробельные символы trim() в JavaScript, в том числе NBSP и BOM. */
    public static String trim(String value) {
        return value.replaceAll("^[\\s\\p{Zs}\\u2028\\u2029\\uFEFF]+|[\\s\\p{Zs}\\u2028\\u2029\\uFEFF]+$", "");
    }
}
