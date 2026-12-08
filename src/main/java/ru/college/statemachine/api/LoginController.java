package ru.college.statemachine.api;

import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
public class LoginController {
    @GetMapping(value = "/login", produces = "text/html;charset=UTF-8")
    public String login(CsrfToken token, @RequestParam(required = false) String error) {
        return """
            <!doctype html>
            <html lang="ru"><head><meta charset="UTF-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>Вход администратора · State Machine</title>
            <link rel="stylesheet" href="/styles.css"></head>
            <body><main class="workspace-content" style="max-width:480px;padding-top:64px">
            <section class="panel" style="padding:28px">
            <h1>Вход администратора</h1><p>Публикация новых схем State Machine.</p>
            %s
            <form method="post" action="/login">
            <input type="hidden" name="%s" value="%s">
            <label class="field-label" for="username">Логин</label>
            <input id="username" name="username" autocomplete="username" required autofocus>
            <label class="field-label" for="password">Пароль</label>
            <input id="password" name="password" type="password" autocomplete="current-password" required>
            <button type="submit" class="button button-primary" style="margin-top:20px">Войти</button>
            </form><p><a href="/">Вернуться к исполнителю</a></p>
            </section></main></body></html>
            """.formatted(error == null ? "" : "<p role=\"alert\">Неверный логин или пароль.</p>",
                token.getParameterName(), token.getToken());
    }
}
