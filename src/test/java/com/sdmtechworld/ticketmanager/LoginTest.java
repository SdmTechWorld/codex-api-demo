package com.sdmtechworld.ticketmanager;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.profiles.active=test")
class LoginTest extends PostgresTestSupport {
    private static final String EMAIL = "login@example.org";
    private static final String PASSWORD = "  exact password  ";
    private final HttpClient client = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;
    @Autowired
    private JsonMapper json;
    @Autowired
    private JwtDecoder decoder;

    @BeforeEach
    void register() throws Exception {
        assertThat(post("register", Map.of("name", "Sam", "email", EMAIL, "password", PASSWORD))
                .statusCode()).isEqualTo(201);
    }

    @AfterEach
    void cleanup() {
        client.close();
        jdbc.update("DELETE FROM users WHERE email = ?", EMAIL);
    }

    private HttpResponse<String> post(String path, Map<String, ?> body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/" + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void issuesVerifiedTokenForRegisteredCustomer() throws Exception {
        var response = post("login", Map.of("email", " LOGIN@example.org ", "password", PASSWORD));
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        var body = json.readTree(response.body());
        assertThat(body.propertyNames()).containsExactlyInAnyOrder("accessToken", "tokenType", "expiresIn");
        assertThat(body.get("tokenType").asString()).isEqualTo("Bearer");
        assertThat(body.get("expiresIn").asInt()).isEqualTo(900);
        var jwt = decoder.decode(body.get("accessToken").asString());
        assertThat(jwt.getSubject()).isEqualTo(jdbc.queryForObject(
                "SELECT id::text FROM users WHERE email = ?", String.class, EMAIL));
        assertThat(jwt.getHeaders().get("alg")).isEqualTo("HS256");
        assertThat(jwt.getClaims()).containsOnlyKeys("iss", "aud", "sub", "iat", "exp");
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    void hidesAccountExistence() throws Exception {
        var wrong = post("login", Map.of("email", EMAIL, "password", PASSWORD.strip()));
        var unknown = post("login", Map.of("email", "missing@example.org", "password", PASSWORD));
        assertThat(wrong.statusCode()).isEqualTo(401);
        assertThat(unknown.statusCode()).isEqualTo(401);
        assertThat(wrong.body()).isEqualTo(unknown.body()).doesNotContain(EMAIL, PASSWORD.strip(), "accessToken");
    }

    @Test
    void rejectsInvalidRequests() throws Exception {
        var missing = post("login", Map.of("email", EMAIL));
        assertThat(missing.statusCode()).isEqualTo(400);
        assertThat(json.readTree(missing.body()).at("/errors/0/field").asString()).isEqualTo("password");
        assertThat(post("login", Map.of("email", EMAIL, "password", PASSWORD, "role", "ADMIN"))
                .statusCode()).isEqualTo(400);
    }
}
