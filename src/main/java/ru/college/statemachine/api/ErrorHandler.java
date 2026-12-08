package ru.college.statemachine.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class ErrorHandler {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Error(String code, String message, String path) {}
    public record Envelope(Error error) {}
    @ExceptionHandler(ApiException.class) ResponseEntity<Envelope> api(ApiException e) {
        return response(e.status, e.code, e.getMessage(), e.path);
    }
    @ExceptionHandler(HttpMessageNotReadableException.class) ResponseEntity<Envelope> json(Exception e) {
        return response(400, "INVALID_JSON", "В теле запроса некорректный JSON.", null);
    }
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class) ResponseEntity<Envelope> media(Exception e) {
        return response(415, "UNSUPPORTED_MEDIA_TYPE", "Передайте тело запроса в JSON.", null);
    }
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class) ResponseEntity<Envelope> method(Exception e) {
        return response(405, "METHOD_NOT_ALLOWED", "Метод не поддерживается.", null);
    }
    @ExceptionHandler(NoResourceFoundException.class) ResponseEntity<Envelope> missing(Exception e) {
        return response(404, "ROUTE_NOT_FOUND", "Маршрут не найден.", null);
    }
    @ExceptionHandler(Exception.class) ResponseEntity<Envelope> unexpected(Exception e) {
        LoggerFactory.getLogger(ErrorHandler.class).error("Ошибка обработки запроса", e);
        return response(500, "INTERNAL_ERROR", "Не удалось обработать запрос.", null);
    }
    private ResponseEntity<Envelope> response(int status, String code, String message, String path) {
        return ResponseEntity.status(status).body(new Envelope(new Error(code, message, path)));
    }
}
