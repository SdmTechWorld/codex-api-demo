package com.sdmtechworld.ticketmanager.config;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.QueryParameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;

@Configuration(proxyBeanMethods = false)
@Profile("local")
class OpenApiConfiguration {
    @Bean
    OpenApiCustomizer ticketApi() {
        return api -> {
            api.info(new Info().title("Ticket Manager API").version("v1")
                    .description("Staff means agents and administrators. Sign in and paste the access token into Authorize."));
            api.getComponents().addSecuritySchemes("bearerAuth", new SecurityScheme()
                    .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT"));
            schemas(api.getComponents());
            api.getPaths().forEach((path, item) -> item.readOperationsMap().forEach((method, operation) -> {
                String route = method + " " + path.substring("/api/v1".length());
                boolean anonymous = route.equals("POST /auth/register") || route.equals("POST /auth/login");
                if (anonymous) {
                    operation.setSecurity(List.of());
                } else {
                    operation.addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
                }
                if (operation.getParameters() != null) {
                    operation.getParameters().removeIf(p -> !"path".equals(p.getIn()));
                    operation.getParameters().forEach(p -> p.setSchema(new StringSchema().format("uuid")));
                }
                switch (route) {
                    case "POST /auth/register" -> describe(operation, "Public. Register a customer.", 201, 400, 409);
                    case "POST /auth/login" -> describe(operation, "Public. Obtain a bearer token.", 200, 400, 401);
                    case "GET /auth/me" -> describe(operation, "Authenticated users. Read your profile.", 200);
                    case "GET /users" -> {
                        describe(operation, "Administrators only. List users.", 200, 400, 403);
                        pagination(operation);
                    }
                    case "PATCH /users/{id}/role" -> describe(operation, "Administrators only. Change a role.",
                            200, 400, 403, 404, 409);
                    case "GET /tickets" -> {
                        describe(operation, "Customers see their own tickets. Agents and administrators see all.",
                                200, 400);
                        ticketFilters(operation);
                        pagination(operation);
                    }
                    case "POST /tickets" -> {
                        operation.setOperationId("createTicket");
                        describe(operation, "Authenticated users. Create an open ticket.", 201, 400);
                        operation.getResponses().get("201").addHeaderObject("Location",
                                new Header().description("Relative URL of the created ticket").schema(new StringSchema()));
                    }
                    case "GET /tickets/{id}" -> describe(operation, "Ticket creator or staff. Read a ticket.", 200, 400, 404);
                    case "PUT /tickets/{id}" -> describe(operation, "Staff or the creator of an OPEN ticket. Edit details.",
                            200, 400, 403, 404);
                    case "DELETE /tickets/{id}" -> describe(operation, "Administrators only. Permanently delete the ticket and comments.",
                            204, 400, 403, 404);
                    case "PATCH /tickets/{id}/assign" -> describe(operation, "Staff only. Assign an agent or send null to unassign.",
                            200, 400, 403, 404, 409);
                    case "PATCH /tickets/{id}/status" -> describe(operation, "Staff only. Change ticket status.",
                            200, 400, 403, 404, 409);
                    case "PATCH /tickets/{id}/priority" -> describe(operation, "Staff only. Change priority.", 200, 400, 403, 404);
                    case "GET /tickets/{id}/comments" -> {
                        describe(operation, "Ticket creator or staff. List comments oldest first.", 200, 400, 404);
                        pagination(operation);
                    }
                    case "POST /tickets/{id}/comments" -> describe(operation, "Ticket creator or staff. Add a comment.",
                            201, 400, 404);
                    case "GET /dashboard/stats" -> describe(operation, "Staff only. Read ticket counts and workloads.", 200, 400, 403);
                }
            }));
        };
    }

    private void schemas(Components components) {
        var schemas = components.getSchemas();
        schemas.forEach((name, schema) -> {
            if (name.endsWith("Request")) {
                schema.setAdditionalProperties(false);
            }
        });
        var registration = schemas.get("RegistrationRequest");
        registration.setRequired(List.of("name", "email", "password"));
        registration.addProperty("name", new StringSchema().minLength(1).maxLength(100));
        registration.addProperty("email", new StringSchema().format("email").maxLength(254));
        registration.addProperty("password", new StringSchema().format("password").writeOnly(true)
                .minLength(12).description("At most 72 UTF-8 bytes."));
        var login = schemas.get("LoginRequest");
        login.setRequired(List.of("email", "password"));
        login.addProperty("password", new StringSchema().format("password").writeOnly(true));
        for (var name : List.of("CreateTicketRequest", "UpdateTicketRequest")) {
            schemas.get(name).addProperty("title", new StringSchema().minLength(1).maxLength(150));
            schemas.get(name).addProperty("description", new StringSchema().minLength(1).maxLength(5000));
        }
        schemas.get("CreateCommentRequest").addProperty("content", new StringSchema().minLength(1).maxLength(2000));
        schemas.get("RoleRequest").setRequired(List.of("role"));
        schemas.get("RoleRequest").addProperty("role", new StringSchema()._enum(List.of("CUSTOMER", "AGENT", "ADMIN")));
        schemas.get("StatusRequest").addProperty("status", statuses());
        schemas.get("PriorityRequest").addProperty("priority", priorities());
        var assignee = new Schema<>().types(Set.of("string", "null")).format("uuid");
        schemas.get("AssignTicketRequest").addProperty("assignedTo", assignee);
        schemas.get("TicketResponse").addProperty("assignedTo", assignee);

        var fieldError = new ObjectSchema().addProperty("field", new StringSchema())
                .addProperty("message", new StringSchema());
        components.addSchemas("ProblemDetail", new ObjectSchema().addProperty("type", new StringSchema())
                .addProperty("title", new StringSchema()).addProperty("status", new IntegerSchema())
                .addProperty("detail", new StringSchema()).addProperty("instance", new StringSchema())
                .addProperty("errors", new ArraySchema().items(fieldError)));
    }

    private Schema<?> statuses() {
        return new StringSchema()._enum(List.of("OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED"));
    }

    private Schema<?> priorities() {
        return new StringSchema()._enum(List.of("LOW", "MEDIUM", "HIGH", "CRITICAL"));
    }

    private void describe(Operation operation, String summary, int success, int... errors) {
        operation.setSummary(summary);
        var responses = operation.getResponses();
        var response = responses.remove("200");
        if (response != null) {
            response.setDescription(HttpStatus.valueOf(success).getReasonPhrase());
            if (success == 204) {
                response.setContent(null);
            }
            responses.addApiResponse(String.valueOf(success), response);
        }
        if (!operation.getSecurity().isEmpty()) {
            error(operation, 401);
        }
        for (int code : errors) {
            error(operation, code);
        }
        error(operation, 500);
    }

    private void error(Operation operation, int code) {
        String title = HttpStatus.valueOf(code).getReasonPhrase();
        var problem = new Schema<>().$ref("#/components/schemas/ProblemDetail");
        var media = new io.swagger.v3.oas.models.media.MediaType().schema(problem);
        if (code == 400 && "createTicket".equals(operation.getOperationId())) {
            media.example(Map.of("type", "about:blank", "status", code, "title", title,
                    "detail", "One or more fields are invalid.", "instance", "/api/v1/tickets",
                    "errors", List.of(Map.of("field", "title", "message", "must not be blank"))));
        } else if (code == 401 && !operation.getSecurity().isEmpty()) {
            media.example(Map.of("type", "about:blank", "status", code, "title", title,
                    "detail", "A valid bearer token is required.", "instance", "/api/v1/tickets"));
        }
        operation.getResponses().addApiResponse(String.valueOf(code), new ApiResponse().description(title)
                .content(new Content().addMediaType("application/problem+json", media)));
    }

    private void pagination(Operation operation) {
        operation.addParametersItem(new QueryParameter().name("page")
                .schema(new IntegerSchema().minimum(BigDecimal.ZERO)._default(0)));
        operation.addParametersItem(new QueryParameter().name("size")
                .schema(new IntegerSchema().minimum(BigDecimal.ONE).maximum(BigDecimal.valueOf(100))._default(20)));
    }

    private void ticketFilters(Operation operation) {
        operation.addParametersItem(new QueryParameter().name("q").description("Literal title or description substring")
                .schema(new StringSchema().minLength(1).maxLength(100)));
        operation.addParametersItem(new QueryParameter().name("status")
                .schema(statuses()));
        operation.addParametersItem(new QueryParameter().name("priority")
                .schema(priorities()));
        operation.addParametersItem(new QueryParameter().name("assignedTo").description("Agent UUID or unassigned")
                .schema(new StringSchema()));
        operation.addParametersItem(new QueryParameter().name("sort").schema(new StringSchema()
                ._enum(List.of("createdAt,asc", "createdAt,desc", "updatedAt,asc", "updatedAt,desc",
                        "title,asc", "title,desc"))._default("createdAt,desc")));
    }
}
