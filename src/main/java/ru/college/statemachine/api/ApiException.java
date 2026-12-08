package ru.college.statemachine.api;

public class ApiException extends RuntimeException {
    public final int status;
    public final String code;
    public final String path;
    public ApiException(int status, String code, String message) { this(status, code, message, null); }
    public ApiException(int status, String code, String message, String path) {
        super(message); this.status = status; this.code = code; this.path = path;
    }
}
