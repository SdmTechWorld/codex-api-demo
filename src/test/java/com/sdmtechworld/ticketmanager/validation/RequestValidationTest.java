package com.sdmtechworld.ticketmanager.validation;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import com.sdmtechworld.ticketmanager.PostgresTestSupport;
import com.sdmtechworld.ticketmanager.security.JwtConfiguration;
import com.sdmtechworld.ticketmanager.user.Role;
import com.sdmtechworld.ticketmanager.user.User;
import com.sdmtechworld.ticketmanager.user.UserRepository;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.profiles.active=test")
class RequestValidationTest extends PostgresTestSupport {
    @LocalServerPort
    private int port;
    @Autowired
    private UserRepository users;
    @Autowired
    private JdbcTemplate database;
    @Autowired
    private JwtEncoder encoder;
    private User admin;
    private String token;
    private UUID ticketId;

    @BeforeEach
    void setup() {
        admin = users.save(new User("Sam", "validation@example.org", "test-hash", Role.ADMIN));
        token = tokenFor(admin);
        ticketId = database.queryForObject("""
                INSERT INTO tickets (title, description, created_by) VALUES ('Original', 'Details', ?) RETURNING id
                """, UUID.class, admin.getId());
    }

    @AfterEach
    void cleanup() {
        database.update("DELETE FROM tickets WHERE created_by = ?", admin.getId());
        users.delete(admin);
    }

    private String tokenFor(User user) {
        var now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer(JwtConfiguration.ISSUER)
                .audience(List.of(JwtConfiguration.AUDIENCE)).subject(user.getId().toString())
                .issuedAt(now).expiresAt(now.plusSeconds(300)).build();
        var header = JwsHeader.with(JwtConfiguration.ALGORITHM).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    private record Endpoint(String method, String path, String body) {}

    private List<Endpoint> writes(String id) {
        var ticket = "/tickets/" + id;
        return List.of(
                new Endpoint("PATCH", "/users/" + id + "/role", "{\"role\":\"AGENT\"}"),
                new Endpoint("PUT", ticket, "{\"title\":\"Edited\",\"description\":\"Updated\"}"),
                new Endpoint("PATCH", ticket + "/assign", "{\"assignedTo\":null}"),
                new Endpoint("PATCH", ticket + "/status", "{\"status\":\"IN_PROGRESS\"}"),
                new Endpoint("PATCH", ticket + "/priority", "{\"priority\":\"HIGH\"}"),
                new Endpoint("POST", ticket + "/comments", "{\"content\":\"Hello\"}"));
    }

    private void rejected(Endpoint endpoint, String body) throws Exception {
        var uri = URI.create("http://localhost:" + port + "/api/v1" + endpoint.path());
        var request = HttpRequest.newBuilder(uri).header("Content-Type", "application/json")
                .method(endpoint.method(), HttpRequest.BodyPublishers.ofString(body));
        if (!endpoint.path().startsWith("/auth/")) {
            request.header("Authorization", "Bearer " + token);
        }
        try (var client = HttpClient.newHttpClient()) {
            var response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).as(endpoint.path()).isEqualTo(400);
            assertThat(response.headers().firstValue("Content-Type").orElseThrow()).startsWith("application/problem+json");
            assertThat(response.body()).doesNotContain("sensitive-marker", "Exception", "stackTrace");
        }
    }

    @Test
    void rejectsMalformedBodiesAcrossAllWriteRoutes() throws Exception {
        var endpoints = new ArrayList<>(writes(ticketId.toString()));
        endpoints.add(new Endpoint("POST", "/auth/register", ""));
        endpoints.add(new Endpoint("POST", "/auth/login", ""));
        endpoints.add(new Endpoint("POST", "/tickets", ""));
        for (var endpoint : endpoints) {
            rejected(endpoint, "{\"password\":\"sensitive-marker\",");
            rejected(endpoint, "null");
        }
    }

    @Test
    void rejectsAmbiguousBodiesBeforeWriting() throws Exception {
        var create = new Endpoint("POST", "/tickets", "{\"title\":\"Title\",\"description\":\"Details\"}");
        rejected(create, create.body() + " {}");
        rejected(create, "{\"title\":\"First\",\"title\":\"Second\",\"description\":\"Details\"}");
        for (var endpoint : writes(ticketId.toString())) {
            rejected(endpoint, endpoint.body() + " null");
        }
        assertThat(database.queryForObject("SELECT count(*) FROM tickets WHERE created_by = ?", Integer.class,
                admin.getId())).isOne();
        assertThat(database.queryForObject("""
                SELECT count(*) FROM tickets WHERE id = ? AND title = 'Original' AND created_at = updated_at
                """, Integer.class, ticketId)).isOne();
        assertThat(database.queryForObject("SELECT count(*) FROM comments WHERE ticket_id = ?", Integer.class,
                ticketId)).isZero();
    }

    @Test
    void rejectsInvalidIdentifiersBeforeLookup() throws Exception {
        for (var id : List.of("not-a-uuid", "1-2-3-4-5")) {
            for (var endpoint : writes(id)) {
                rejected(endpoint, endpoint.body());
            }
            rejected(new Endpoint("GET", "/tickets/" + id, ""), "");
            rejected(new Endpoint("DELETE", "/tickets/" + id, ""), "");
            rejected(new Endpoint("GET", "/tickets/" + id + "/comments", ""), "");
            rejected(new Endpoint("GET", "/tickets?assignedTo=" + id, ""), "");
            rejected(new Endpoint("PATCH", "/tickets/" + ticketId + "/assign", ""),
                    "{\"assignedTo\":\"" + id + "\"}");
        }
    }
}
