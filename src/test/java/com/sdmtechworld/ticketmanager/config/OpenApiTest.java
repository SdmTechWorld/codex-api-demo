package com.sdmtechworld.ticketmanager.config;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.json.JsonMapper;

import com.sdmtechworld.ticketmanager.PostgresTestSupport;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.profiles.active=local", "POSTGRES_DB=docs", "POSTGRES_USER=docs",
                "POSTGRES_PASSWORD=test-only"})
class OpenApiTest extends PostgresTestSupport {
    @LocalServerPort
    private int port;
    @Autowired
    private JsonMapper json;

    private String get(String path) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build();
        try (var client = HttpClient.newHttpClient()) {
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).as(path).isEqualTo(200);
            return response.body();
        }
    }

    @Test
    void localUiServesTheBearerContract() throws Exception {
        assertThat(get("/swagger-ui/index.html")).contains("swagger-ui-bundle.js");
        assertThat(get("/v3/api-docs/swagger-config")).contains("/v3/api-docs");
        var spec = json.readTree(get("/v3/api-docs"));
        assertThat(spec.at("/components/securitySchemes/bearerAuth/scheme").asString()).isEqualTo("bearer");
        var paths = spec.get("paths");
        var expected = List.of("post /auth/register 201", "post /auth/login 200", "get /auth/me 200",
                "get /users 200", "patch /users/{id}/role 200", "get /tickets 200", "post /tickets 201",
                "get /tickets/{id} 200", "put /tickets/{id} 200", "delete /tickets/{id} 204",
                "patch /tickets/{id}/assign 200", "patch /tickets/{id}/status 200",
                "patch /tickets/{id}/priority 200", "get /tickets/{id}/comments 200",
                "post /tickets/{id}/comments 201", "get /dashboard/stats 200");
        for (var route : expected) {
            var parts = route.split(" ");
            var op = paths.path("/api/v1" + parts[1]).path(parts[0]);
            assertThat(op.path("responses").has(parts[2])).as(route).isTrue();
            assertThat(op.path("summary").asString()).as(route).isNotBlank();
            boolean authenticated = !route.startsWith("post /auth/");
            assertThat(op.at("/security/0").has("bearerAuth")).as(route).isEqualTo(authenticated);
            if (authenticated) {
                assertThat(op.at("/responses/401/content").has("application/problem+json")).as(route).isTrue();
            }
            if (!parts[0].equals("get") && !parts[0].equals("delete")) {
                assertThat(op.at("/requestBody/content/application~1json").has("schema")).as(route).isTrue();
            }
        }
        var schemas = spec.at("/components/schemas");
        assertThat(schemas.at("/RegistrationRequest/required").size()).isEqualTo(3);
        assertThat(schemas.at("/AssignTicketRequest/properties/assignedTo/type").toString()).contains("null", "string");
        assertThat(schemas.at("/ProblemDetail/properties").has("errors")).isTrue();
        var params = paths.get("/api/v1/tickets").at("/get/parameters");
        assertThat(params.size()).isEqualTo(7);
        assertThat(params.toString()).contains("assignedTo", "sort", "maximum", "100");
    }
}
