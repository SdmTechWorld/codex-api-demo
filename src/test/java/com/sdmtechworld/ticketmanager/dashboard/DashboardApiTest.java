package com.sdmtechworld.ticketmanager.dashboard;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import tools.jackson.databind.json.JsonMapper;

import com.sdmtechworld.ticketmanager.PostgresTestSupport;
import com.sdmtechworld.ticketmanager.security.JwtConfiguration;
import com.sdmtechworld.ticketmanager.ticket.Priority;
import com.sdmtechworld.ticketmanager.ticket.TicketStatus;
import com.sdmtechworld.ticketmanager.user.Role;
import com.sdmtechworld.ticketmanager.user.User;
import com.sdmtechworld.ticketmanager.user.UserRepository;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.profiles.active=test")
class DashboardApiTest extends PostgresTestSupport {
    @LocalServerPort
    private int port;
    @Autowired
    private UserRepository users;
    @Autowired
    private JdbcTemplate database;
    @Autowired
    private JwtEncoder encoder;
    @Autowired
    private JsonMapper json;
    private User actor;
    private User owner;

    private String authenticate(Role role) {
        actor = users.save(new User("Sam", "dashboard@example.org", "test-hash", role));
        return tokenFor(actor);
    }

    private String tokenFor(User user) {
        var now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer(JwtConfiguration.ISSUER)
                .audience(List.of(JwtConfiguration.AUDIENCE)).subject(user.getId().toString())
                .issuedAt(now).expiresAt(now.plusSeconds(300)).build();
        var header = JwsHeader.with(JwtConfiguration.ALGORITHM).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    @AfterEach
    void cleanup() {
        if (owner != null) {
            database.update("DELETE FROM tickets WHERE created_by = ?", owner.getId());
            users.delete(owner);
        }
        if (actor != null) {
            users.delete(actor);
        }
    }

    private HttpResponse<String> get(String token, String query) throws Exception {
        var uri = URI.create("http://localhost:" + port + "/api/v1/dashboard/stats" + query);
        var request = HttpRequest.newBuilder(uri);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private DashboardStats stats(String token) throws Exception {
        var response = get(token, "");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).doesNotContain("example.org", "test-hash", "Private");
        return json.readValue(response.body(), DashboardStats.class);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"AGENT", "ADMIN"})
    void staffSeeAllTicketsIncludingClosedAndZeroBuckets(Role role) throws Exception {
        var token = authenticate(role);
        owner = users.save(new User("Lee", "dashboard-owner@example.org", "test-hash", Role.CUSTOMER));
        database.update("""
                INSERT INTO tickets (created_by, title, description, status, priority) VALUES
                (?, 'Private', 'A', 'OPEN', 'HIGH'),
                (?, 'Private', 'B', 'OPEN', 'HIGH'),
                (?, 'Private', 'C', 'OPEN', 'LOW'),
                (?, 'Private', 'D', 'IN_PROGRESS', 'MEDIUM'),
                (?, 'Private', 'E', 'CLOSED', 'HIGH')
                """, owner.getId(), owner.getId(), owner.getId(), owner.getId(), owner.getId());
        var result = stats(token);
        assertThat(result.total()).isEqualTo(5);
        assertThat(result.byStatus()).isEqualTo(Map.of(TicketStatus.OPEN, 3L, TicketStatus.IN_PROGRESS, 1L,
                TicketStatus.RESOLVED, 0L, TicketStatus.CLOSED, 1L));
        assertThat(result.byPriority()).isEqualTo(Map.of(Priority.LOW, 1L, Priority.MEDIUM, 1L,
                Priority.HIGH, 3L, Priority.CRITICAL, 0L));
    }

    @Test
    void emptyDashboardIncludesEveryCategory() throws Exception {
        var result = stats(authenticate(Role.ADMIN));
        assertThat(result.total()).isZero();
        assertThat(result.byStatus()).containsOnlyKeys(TicketStatus.values()).allSatisfy((key, count) -> assertThat(count).isZero());
        assertThat(result.byPriority()).containsOnlyKeys(Priority.values()).allSatisfy((key, count) -> assertThat(count).isZero());
    }

    @Test
    void requiresStaffAndHonorsRoleChanges() throws Exception {
        assertThat(get(null, "").statusCode()).isEqualTo(401);
        var token = authenticate(Role.AGENT);
        assertThat(get(token, "?status=OPEN").statusCode()).isEqualTo(400);
        database.update("UPDATE users SET role = 'CUSTOMER' WHERE id = ?", actor.getId());
        var denied = get(token, "");
        assertThat(denied.statusCode()).isEqualTo(403);
        assertThat(denied.body()).doesNotContain("byStatus", "byPriority", "total");
    }
}
