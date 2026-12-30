package com.project.fintech.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

/** Swagger UI: http://localhost:8080/swagger-ui.html  (click "Authorize" and paste the access token). */
@Configuration
public class OpenApiConfig {

    public static final String BEARER = "bearerAuth";

    @Bean
    public OpenAPI fintechOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("FinTech Transaction Processing API")
                        .version("v1")
                        .description("""
                                Learning project that simulates a banking backend: accounts, deposits, withdrawals,
                                transfers, idempotency, a SIMULATED rule-based risk engine, notifications and audit logs.
                                Not a real bank and not compliant with banking regulations.

                                Auth: POST /api/v1/auth/login, then click Authorize and paste the accessToken.
                                Money-moving endpoints require an Idempotency-Key header (a UUID works well)."""))
                .components(new Components()
                        .addSecuritySchemes(BEARER, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT"))
                        .addSchemas("ErrorResponse", new Schema<Map<String, Object>>()
                                .type("object")
                                .example(Map.of("success", false, "message", "Account not found with id 99",
                                        "timestamp", "2026-09-23T10:00:00Z"))))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }

    /** Documents the error responses every endpoint can return, in the standard ApiResponse shape. */
    @Bean
    public OperationCustomizer standardErrorResponses() {
        return (operation, handlerMethod) -> {
            ApiResponses responses = operation.getResponses();
            add(responses, "400", "Validation failed or malformed request");
            add(responses, "401", "Missing, invalid, expired or revoked access token");
            add(responses, "403", "Authenticated but not allowed (e.g. not ADMIN)");
            add(responses, "404", "Resource not found (or not owned by the caller)");
            add(responses, "429", "Rate limit exceeded; see Retry-After header");
            add(responses, "500", "Unexpected error (details are only in server logs)");
            return operation;
        };
    }

    private static void add(ApiResponses responses, String code, String description) {
        responses.putIfAbsent(code, new ApiResponse().description(description)
                .content(new Content().addMediaType("application/json",
                        new MediaType().schema(new Schema<>().$ref("#/components/schemas/ErrorResponse")))));
    }
}
