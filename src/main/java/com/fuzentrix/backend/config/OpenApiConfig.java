package com.fuzentrix.backend.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "Fuzentrix API",
                version = "1.0",
                description = "Fuzentrix EdTech Backend API"
        )
)
public class OpenApiConfig {
}
