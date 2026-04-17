package com.fuzentrix.backend.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fuzentrix.backend.dto.common.ApiResult;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity   // enables @PreAuthorize on controllers
public class SecurityConfig {

    private final ObjectMapper objectMapper;

    public SecurityConfig(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(
                    "/api/health/**",
                    "/swagger-ui/**",
                    "/swagger-ui.html",
                    "/v3/api-docs/**"
                ).permitAll()
                // TODO: Replace permitAll() with JWT token validation when auth is implemented.
                // At that point, also add authenticationEntryPoint here for 401 responses.
                .anyRequest().permitAll()
            )
            .exceptionHandling(ex -> ex
                // Returns ApiResult JSON for 403 (@PreAuthorize failures reach here, not GlobalExceptionHandler)
                .accessDeniedHandler((request, response, e) -> {
                    response.setStatus(403);
                    response.setContentType("application/json");
                    response.getWriter().write(objectMapper.writeValueAsString(
                        ApiResult.error(403, "Access denied")));
                })
            );
        return http.build();
    }
}
