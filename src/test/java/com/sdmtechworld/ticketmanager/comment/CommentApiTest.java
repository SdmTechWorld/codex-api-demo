package com.sdmtechworld.ticketmanager.comment;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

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
import com.sdmtechworld.ticketmanager.ticket.Ticket;
import com.sdmtechworld.ticketmanager.ticket.TicketRepository;
import com.sdmtechworld.ticketmanager.ticket.TicketResponse;
import com.sdmtechworld.ticketmanager.user.Role;
import com.sdmtechworld.ticketmanager.user.User;
import com.sdmtechworld.ticketmanager.user.UserRepository;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.profiles.active=test")
class CommentApiTest extends PostgresTestSupport {
    @LocalServerPort
    private int port;
    @Autowired
    private UserRepository users;
    @Autowired
    private TicketRepository tickets;
    @Autowired
    private JdbcTemplate database;
    @Autowired
    private JwtEncoder encoder;
    @Autowired
    private JsonMapper json;
    @Autowired
    private CommentRepository comments;
    private User owner;
    private User actor;
    private UUID id;

    private String setup(Role role, boolean ownsTicket) {
        owner = users.save(new User("Owner", "owner@example.org", "test-hash", Role.CUSTOMER));
        actor = ownsTicket ? owner : users.save(new User("Sam", "actor@example.org", "test-hash", role));
        id = tickets.save(new Ticket("Login", "Details", owner, Priority.HIGH)).getId();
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
        if (id != null) {
            tickets.deleteById(id);
        }
        if (actor != null && actor != owner) {
            users.delete(actor);
        }
        if (owner != null) {
            users.delete(owner);
        }
    }

    private HttpResponse<String> post(String token, String ticketId, String body) throws Exception {
        var uri = URI.create("http://localhost:" + port + "/api/v1/tickets/" + ticketId + "/comments");
        var request = HttpRequest.newBuilder(uri).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private TicketResponse stored() {
        return TicketResponse.from(tickets.findById(id).orElseThrow());
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void ownerAndStaffCanCommentAfterClosure(Role role) throws Exception {
        var token = setup(role, role == Role.CUSTOMER);
        database.update("UPDATE tickets SET status = 'CLOSED' WHERE id = ?", id);
        var before = stored();
        var response = post(token, id.toString(), "{\"content\":\"  First\\nSecond  \"}");
        assertThat(response.statusCode()).isEqualTo(201);
        var result = json.readValue(response.body(), CommentResponse.class);
        assertThat(result.ticketId()).isEqualTo(id);
        assertThat(result.authorId()).isEqualTo(actor.getId());
        assertThat(result.content()).isEqualTo("First\nSecond");
        assertThat(result.createdAt()).isNotNull();
        assertThat(CommentResponse.from(comments.findById(result.id()).orElseThrow())).isEqualTo(result);
        assertThat(stored()).isEqualTo(before);
    }

    @Test
    void rejectsInvalidContentAndSpoofedFieldsWithoutWriting() throws Exception {
        var token = setup(Role.CUSTOMER, true);
        var before = stored();
        for (var body : List.of("{", "{}", "{\"content\":null}", "{\"content\":123}", "{\"content\":\"   \"}",
                "{\"content\":\"ok\",\"authorId\":null}", "{\"content\":\"ok\",\"ticketId\":null}",
                "{\"content\":\"ok\",\"createdAt\":null}", "{\"content\":\"" + "a".repeat(2001) + "\"}")) {
            var response = post(token, id.toString(), body);
            assertThat(response.statusCode()).isEqualTo(400);
            assertThat(response.headers().firstValue("Content-Type").orElseThrow()).startsWith("application/problem+json");
        }
        assertThat(post(token, "1-2-3-4-5", "{\"content\":\"ok\"}").statusCode()).isEqualTo(400);
        assertNoComments();
        assertThat(stored()).isEqualTo(before);
        var limit = "😀".repeat(2000);
        var result = post(token, id.toString(), "{\"content\":\" " + limit + " \"}");
        assertThat(result.statusCode()).isEqualTo(201);
        assertThat(json.readValue(result.body(), CommentResponse.class).content()).isEqualTo(limit);
    }

    @Test
    void hidesInaccessibleTicketsAndRequiresAuthentication() throws Exception {
        var token = setup(Role.CUSTOMER, false);
        var content = "{\"content\":\"Hello\"}";
        assertThat(post(null, id.toString(), content).statusCode()).isEqualTo(401);
        for (var target : List.of(id, UUID.randomUUID())) {
            var response = post(token, target.toString(), content);
            assertThat(response.statusCode()).isEqualTo(404);
            assertThat(json.readTree(response.body()).get("detail").asString()).isEqualTo("Ticket not found.");
        }
        assertNoComments();
    }

    private void assertNoComments() {
        assertThat(database.queryForObject("SELECT count(*) FROM comments WHERE ticket_id = ?", Integer.class, id))
                .isZero();
    }

    private HttpResponse<String> get(String token, UUID ticketId, String query) throws Exception {
        var uri = URI.create("http://localhost:" + port + "/api/v1/tickets/" + ticketId + "/comments" + query);
        var request = HttpRequest.newBuilder(uri);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private CommentController.CommentPage page(String token, String query) throws Exception {
        var response = get(token, id, query);
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readValue(response.body(), CommentController.CommentPage.class);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"AGENT", "ADMIN"})
    void ownerAndStaffShareTheConversationAfterClosure(Role role) throws Exception {
        var staff = setup(role, false);
        var customer = tokenFor(owner);
        assertThat(page(customer, "")).isEqualTo(new CommentController.CommentPage(List.of(), 0, 20, 0, 0));
        var first = post(customer, id.toString(), "{\"content\":\"Question\"}");
        database.update("UPDATE tickets SET status = 'CLOSED' WHERE id = ?", id);
        var second = post(staff, id.toString(), "{\"content\":\"Answer\"}");
        var expected = List.of(json.readValue(first.body(), CommentResponse.class),
                json.readValue(second.body(), CommentResponse.class));
        for (var token : List.of(customer, staff)) {
            assertThat(page(token, "").items()).containsExactlyElementsOf(expected);
        }
        tickets.deleteById(id);
        assertThat(get(staff, id, "").statusCode()).isEqualTo(404);
        assertThat(post(staff, id.toString(), "{\"content\":\"Hello\"}").statusCode()).isEqualTo(404);
    }

    @Test
    void ordersByTimestampThenUuidAcrossPagesAndScopesCounts() throws Exception {
        var token = setup(Role.CUSTOMER, true);
        var other = tickets.save(new Ticket("Another", "Details", owner, Priority.LOW));
        try {
            post(token, other.getId().toString(), "{\"content\":\"Unrelated\"}");
            database.update("""
                    INSERT INTO comments (id, ticket_id, author_id, content, created_at) VALUES
                    ('00000000-0000-0000-0000-000000000002', ?, ?, 'Third', '2026-02-02'),
                    ('00000000-0000-0000-0000-000000000001', ?, ?, 'Second', '2026-02-02'),
                    ('00000000-0000-0000-0000-000000000003', ?, ?, 'First', '2026-02-01')
                    """, id, owner.getId(), id, owner.getId(), id, owner.getId());
            var first = page(token, "?size=2");
            assertThat(first.items()).extracting(CommentResponse::content).containsExactly("First", "Second");
            assertThat(first.totalElements()).isEqualTo(3);
            assertThat(first.totalPages()).isEqualTo(2);
            assertThat(page(token, "?page=1&size=2").items()).extracting(CommentResponse::content)
                    .containsExactly("Third");
            assertThat(page(token, "?page=2&size=2"))
                    .isEqualTo(new CommentController.CommentPage(List.of(), 2, 2, 3, 2));
        } finally {
            tickets.delete(other);
        }
    }

    @Test
    void hidesCommentsAndTotalsFromOtherCustomers() throws Exception {
        var token = setup(Role.CUSTOMER, false);
        assertThat(post(tokenFor(owner), id.toString(), "{\"content\":\"Private\"}").statusCode()).isEqualTo(201);
        assertThat(get(null, id, "").statusCode()).isEqualTo(401);
        for (var target : List.of(id, UUID.randomUUID())) {
            var response = get(token, target, "");
            assertThat(response.statusCode()).isEqualTo(404);
            assertThat(response.body()).doesNotContain("Private", "items", "totalElements", "totalPages");
        }
    }

    @Test
    void rejectsInvalidPagination() throws Exception {
        var token = setup(Role.CUSTOMER, true);
        for (var query : List.of("?page=-1", "?page=", "?page=1&page=2", "?size=101", "?size=0",
                "?size=1.5", "?page=2147483647", "?size=9999999999", "?sort=id")) {
            var response = get(token, id, query);
            assertThat(response.statusCode()).as(query).isEqualTo(400);
            assertThat(json.readTree(response.body()).has("errors")).isTrue();
        }
    }
}
