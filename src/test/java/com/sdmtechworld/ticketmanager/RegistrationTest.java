package com.sdmtechworld.ticketmanager;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import tools.jackson.databind.json.JsonMapper;

import com.sdmtechworld.ticketmanager.user.Role;
import com.sdmtechworld.ticketmanager.user.UserRepository;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.profiles.active=test")
class RegistrationTest extends PostgresTestSupport {
    private static final String PASSWORD = "  keep spaces  ";
    private static final String EMAIL = "register@example.org";

    @LocalServerPort
    private int port;
    @Autowired
    private UserRepository users;
    @Autowired
    private JsonMapper json;

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM users WHERE email = ?", EMAIL);
    }

    private HttpRequest request(String body) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/register"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
    }

    private String account(String email) {
        return json.writeValueAsString(Map.of("name", " Sam ", "email", email, "password", PASSWORD));
    }

    @Test
    void createsOnlyACustomerAndReturnsPublicFields() throws Exception {
        try (var client = HttpClient.newHttpClient()) {
            var response = client.send(request(account(" Register@EXAMPLE.org ")), HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(201);
            var saved = users.findByEmail(EMAIL).orElseThrow();
            assertThat(saved.getRole()).isEqualTo(Role.CUSTOMER);
            assertThat(new BCryptPasswordEncoder().matches(PASSWORD, saved.getPasswordHash())).isTrue();
            var body = json.readTree(response.body());
            assertThat(body.propertyNames()).containsExactlyInAnyOrder("id", "name", "email", "role", "createdAt");
            assertThat(body.get("id").asString()).isEqualTo(saved.getId().toString());
            assertThat(body.get("name").asString()).isEqualTo("Sam");
            assertThat(body.get("email").asString()).isEqualTo(EMAIL);
            assertThat(body.get("role").asString()).isEqualTo("CUSTOMER");
            assertThat(body.get("createdAt").asString()).isEqualTo(saved.getCreatedAt().toString());
        }
    }

    @Test
    void concurrentDuplicatesCreateOneRow() {
        try (var client = HttpClient.newHttpClient()) {
            var first = client.sendAsync(request(account(EMAIL)), HttpResponse.BodyHandlers.ofString());
            var second = client.sendAsync(request(account(" Register@example.org ")), HttpResponse.BodyHandlers.ofString());
            assertThat(java.util.List.of(first.join().statusCode(), second.join().statusCode()))
                    .containsExactlyInAnyOrder(201, 409);
            var conflict = first.join().statusCode() == 409 ? first.join() : second.join();
            assertThat(conflict.headers().firstValue("Content-Type").orElseThrow())
                    .startsWith("application/problem+json");
            assertThat(conflict.body()).doesNotContain(PASSWORD, "password", "INSERT");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE email = ?", Integer.class, EMAIL))
                    .isOne();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "\"role\":\"ADMIN\"", "\"role\":null", "\"extra\":true"
    })
    void rejectsUnexpectedFields(String field) throws Exception {
        rejects(account(EMAIL).replace("}", "," + field + "}"));
    }

    @Test
    void rejectsNonStringFields() throws Exception {
        rejects(account(EMAIL).replace("\" Sam \"", "true"));
        rejects(account(EMAIL).replace("\"" + PASSWORD + "\"", "123456789012"));
    }

    @Test
    void rejectsInvalidInputWithoutDisclosingCredentials() throws Exception {
        rejects(account("invalid"));
        rejects(account(EMAIL).replace(" Sam ", "  "));
        rejects(account(EMAIL).replace(" Sam ", "s".repeat(101)));
        rejects(account(EMAIL).replace(PASSWORD, "short"));
        rejects(account(EMAIL).replace(PASSWORD, "é".repeat(37)));
        rejects("{}");
        rejects("{");
    }

    private void rejects(String payload) throws Exception {
        try (var client = HttpClient.newHttpClient()) {
            var response = client.send(request(payload), HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(400);
            assertThat(response.headers().firstValue("Content-Type").orElseThrow())
                    .startsWith("application/problem+json");
            assertThat(response.body()).doesNotContain(PASSWORD, "short", "password_hash", "Exception");
            assertThat(users.count()).isZero();
        }
    }
}
