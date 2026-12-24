package com.sdmtechworld.ticketmanager;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import tools.jackson.databind.json.JsonMapper;

import com.sdmtechworld.ticketmanager.security.JwtConfiguration;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.profiles.active=test")
class UserManagementTest extends PostgresTestSupport {
    @LocalServerPort
    private int port;
    @Autowired
    private JwtEncoder encoder;
    @Autowired
    private JsonMapper json;
    private final HttpClient client = HttpClient.newHttpClient();
    private UUID admin;
    private UUID customer;
    private UUID agent;

    @BeforeEach
    void setup() {
        admin = create("ADMIN");
        customer = create("CUSTOMER");
        agent = create("AGENT");
    }

    private UUID create(String role) {
        return jdbc.queryForObject(INSERT_USER + " RETURNING id", UUID.class,
                role, UUID.randomUUID() + "@management.example", "private-hash", role);
    }

    @AfterEach
    void cleanup() {
        client.close();
        jdbc.update("DELETE FROM tickets WHERE created_by = ?", customer);
        jdbc.update("DELETE FROM users WHERE email LIKE '%@management.example'");
    }

    private String token(UUID id) {
        var now = Instant.now();
        var claims = JwtClaimsSet.builder().subject(id.toString()).issuer(JwtConfiguration.ISSUER)
                .audience(List.of(JwtConfiguration.AUDIENCE)).issuedAt(now).expiresAt(now.plusSeconds(300)).build();
        var header = JwsHeader.with(JwtConfiguration.ALGORITHM).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    private HttpRequest.Builder request(String bearer, String suffix) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/users" + suffix))
                .timeout(Duration.ofSeconds(15)).header("Authorization", "Bearer " + bearer);
    }

    private HttpRequest patch(String bearer, UUID target, String role) {
        return request(bearer, "/" + target + "/role").header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString("{\"role\":\"" + role + "\"}")).build();
    }

    private String send(HttpRequest request, int expected) throws Exception {
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(expected);
        assertThat(response.body()).doesNotContain("password", "private-hash");
        if (expected >= 400) {
            assertThat(response.headers().firstValue("Content-Type").orElseThrow())
                    .startsWith("application/problem+json");
            assertThat(json.readTree(response.body()).get("status").asInt()).isEqualTo(expected);
        }
        return response.body();
    }

    @Test
    void listsPublicFieldsInIdOrderWithStableTotals() throws Exception {
        var bearer = token(admin);
        var defaults = json.readTree(send(request(bearer, "").build(), 200));
        assertThat(defaults.get("page").asInt()).isZero();
        assertThat(defaults.get("size").asInt()).isEqualTo(20);
        var ids = jdbc.queryForList("SELECT id::text FROM users ORDER BY id", String.class);
        var page = json.readTree(send(request(bearer, "?page=1&size=2").build(), 200));
        assertThat(page.get("page").asInt()).isOne();
        assertThat(page.get("size").asInt()).isEqualTo(2);
        assertThat(page.get("totalElements").asInt()).isEqualTo(3);
        assertThat(page.get("totalPages").asInt()).isEqualTo(2);
        assertThat(page.get("items").size()).isOne();
        assertThat(page.at("/items/0/id").asString()).isEqualTo(ids.get(2));
        assertThat(page.at("/items/0").propertyNames()).containsExactlyInAnyOrder(
                "id", "name", "email", "role", "createdAt");
        assertThat(json.readTree(send(request(bearer, "?page=2").build(), 200)).get("items").size()).isZero();
    }

    @Test
    void rejectsInvalidInputsAndMissingTargets() throws Exception {
        var bearer = token(admin);
        for (String query : List.of("page=-1", "size=0", "size=101", "page=a", "size=1&size=2", "sort=id")) {
            send(request(bearer, "?" + query).build(), 400);
        }
        send(request(bearer, "/not-a-uuid/role").header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString("{\"role\":\"ADMIN\"}")).build(), 400);
        send(patch(bearer, UUID.randomUUID(), "AGENT"), 404);
        send(patch(bearer, customer, "OWNER"), 400);
        for (String body : List.of("{}", "{\"role\":1}", "{\"role\":\"ADMIN\",\"name\":\"x\"}")) {
            send(request(bearer, "/" + customer + "/role").header("Content-Type", "application/json")
                    .method("PATCH", HttpRequest.BodyPublishers.ofString(body)).build(), 400);
        }
        send(request(token(customer), "").build(), 403);
    }

    @Test
    void blocksSelfPromotionAndAppliesAdminChangesImmediately() throws Exception {
        for (UUID id : List.of(customer, agent)) {
            send(request(token(id), "").build(), 403);
            send(patch(token(id), id, "ADMIN"), 403);
        }
        var existingToken = token(customer);
        var changed = json.readTree(send(patch(token(admin), customer, "ADMIN"), 200));
        assertThat(changed.get("role").asString()).isEqualTo("ADMIN");
        send(request(existingToken, "").build(), 200);
        send(patch(token(admin), customer, "CUSTOMER"), 200);
        send(request(existingToken, "").build(), 403);
    }

    @Test
    void refusesToRemoveLastAdminOrChangeAssignedAgent() throws Exception {
        jdbc.update("""
                INSERT INTO tickets (title, description, created_by, assigned_to)
                VALUES ('Test', 'Assigned', ?, ?)
                """, customer, agent);
        var bearer = token(admin);
        send(patch(bearer, admin, "CUSTOMER"), 409);
        send(patch(bearer, agent, "AGENT"), 200);
        send(patch(bearer, agent, "ADMIN"), 409);
        send(patch(bearer, agent, "CUSTOMER"), 409);
        assertThat(jdbc.queryForObject("SELECT role FROM users WHERE id = ?", String.class, agent)).isEqualTo("AGENT");
        assertThat(jdbc.queryForObject("SELECT assigned_to FROM tickets WHERE created_by = ?", UUID.class, customer))
                .isEqualTo(agent);
    }

    @Test
    void competingAdminsCannotDemoteEachOtherAfterLosingAuthority() {
        UUID other = create("ADMIN");
        var first = client.sendAsync(patch(token(admin), other, "AGENT"), HttpResponse.BodyHandlers.discarding());
        var second = client.sendAsync(patch(token(other), admin, "CUSTOMER"), HttpResponse.BodyHandlers.discarding());
        assertThat(List.of(first.join().statusCode(), second.join().statusCode())).containsExactlyInAnyOrder(200, 403);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE role = 'ADMIN'", Integer.class)).isOne();
    }

    @Test
    void concurrentSelfDemotionsLeaveOneAdmin() {
        UUID other = create("ADMIN");
        var first = client.sendAsync(patch(token(admin), admin, "AGENT"), HttpResponse.BodyHandlers.discarding());
        var second = client.sendAsync(patch(token(other), other, "CUSTOMER"), HttpResponse.BodyHandlers.discarding());
        assertThat(List.of(first.join().statusCode(), second.join().statusCode())).containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE role = 'ADMIN'", Integer.class)).isOne();
    }
}
