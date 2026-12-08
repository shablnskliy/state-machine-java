package ru.college.statemachine.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.*;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.*;

@Configuration
public class SecurityConfig {
    @Bean UserDetailsService users(@Value("${machine.admin-password}") String password) {
        return new InMemoryUserDetailsManager(User.withUsername("admin")
            .password("{bcrypt}" + new BCryptPasswordEncoder().encode(password)).roles("ADMIN").build());
    }
    @Bean SecurityFilterChain security(HttpSecurity http, ObjectMapper json,
            @Value("${machine.allowed-origins}") List<String> origins) throws Exception {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(origins);
        cors.setAllowedMethods(List.of("GET", "POST", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Content-Type", "Accept"));
        cors.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/v1/**", cors);
        http.cors(c -> c.configurationSource(source))
            // API использует JSON и проверку Origin. Стандартная форма входа сохраняет CSRF-токен.
            .csrf(c -> c.ignoringRequestMatchers("/api/v1/**"))
            .authorizeHttpRequests(a -> a
                .requestMatchers(HttpMethod.POST, "/api/v1/schemas").hasRole("ADMIN")
                .anyRequest().permitAll())
            .formLogin(f -> f.loginPage("/login").defaultSuccessUrl("/", true).permitAll())
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, res, ex) -> error(json, res, 401, "UNAUTHORIZED", "Войдите как администратор: /login"))
                .accessDeniedHandler((req, res, ex) -> error(json, res, 403, "FORBIDDEN", "Недостаточно прав.")))
            .addFilterBefore(new OncePerRequestFilter() {
                @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                                           FilterChain chain) throws ServletException, IOException {
                    response.setHeader("Cache-Control", "no-store");
                    if (request.getRequestURI().startsWith("/api/v1/") && request.getMethod().equals("POST")) {
                        String origin = request.getHeader("Origin");
                        if (origin != null && !origins.contains(origin)) {
                            error(json, response, 403, "UNTRUSTED_ORIGIN", "Источник запроса не разрешён."); return;
                        }
                        String type = request.getContentType();
                        if (type == null || !type.split(";", 2)[0].trim().equalsIgnoreCase("application/json")) {
                            error(json, response, 415, "UNSUPPORTED_MEDIA_TYPE", "Передайте тело запроса в JSON."); return;
                        }
                    }
                    chain.doFilter(request, response);
                }
            }, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
    private static void error(ObjectMapper json, HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        json.writeValue(response.getOutputStream(), Map.of("error", Map.of("code", code, "message", message)));
    }
}
