package com.sdmtechworld.ticketmanager.ticket;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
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
import com.sdmtechworld.ticketmanager.user.Role;
import com.sdmtechworld.ticketmanager.user.User;
import com.sdmtechworld.ticketmanager.user.UserRepository;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.profiles.active=test")
class TicketApiTest extends PostgresTestSupport {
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
    private UUID creatorId;
    private User other;

    private String authenticate(Role role) {
        creatorId = users.save(new User("Sam", "creator@example.org", "test-hash", role)).getId();
        var now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer(JwtConfiguration.ISSUER)
                .audience(List.of(JwtConfiguration.AUDIENCE)).subject(creatorId.toString())
                .issuedAt(now).expiresAt(now.plusSeconds(300)).build();
        var header = JwsHeader.with(JwtConfiguration.ALGORITHM).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    @AfterEach
    void cleanup() {
        if (other != null) {
            database.update("DELETE FROM tickets WHERE created_by = ?", other.getId());
        }
        if (creatorId != null) {
            database.update("DELETE FROM tickets WHERE created_by = ?", creatorId);
            if (other != null) {
                users.delete(other);
            }
            users.deleteById(creatorId);
        }
    }

    private HttpResponse<String> post(String token, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/tickets"))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void createsAnOpenUnassignedTicketForTheCaller(Role role) throws Exception {
        var token = authenticate(role);
        var response = post(token, """
                {"title":" Login ","description":" Timeout "}
                """);
        assertThat(response.statusCode()).isEqualTo(201);
        var body = json.readValue(response.body(), TicketResponse.class);
        assertThat(response.headers().firstValue("Location")).contains("/api/v1/tickets/" + body.id());
        assertThat(body.createdBy()).isEqualTo(creatorId);
        assertThat(body.status()).isEqualTo(TicketStatus.OPEN);
        assertThat(body.priority()).isEqualTo(Priority.MEDIUM);
        assertThat(body.assignedTo()).isNull();
        assertThat(body.createdAt()).isNotNull().isEqualTo(body.updatedAt());
        assertThat(body.title()).isEqualTo("Login");
        assertThat(body.description()).isEqualTo("Timeout");
        var detail = get(token, response.headers().firstValue("Location").orElseThrow());
        assertThat(detail.statusCode()).isEqualTo(200);
        assertThat(json.readValue(detail.body(), TicketResponse.class)).isEqualTo(body);
        var saved = tickets.findById(body.id()).orElseThrow();
        assertThat(TicketResponse.from(saved)).isEqualTo(body);
    }

    @Test
    void acceptsExplicitPriority() throws Exception {
        var response = post(authenticate(Role.CUSTOMER), """
                {"title":"Login","description":"Timeout","priority":"CRITICAL"}
                """);
        assertThat(response.statusCode()).isEqualTo(201);
        var body = json.readValue(response.body(), TicketResponse.class);
        assertThat(body.priority()).isEqualTo(Priority.CRITICAL);
        assertThat(tickets.findById(body.id()).orElseThrow().getPriority()).isEqualTo(Priority.CRITICAL);
    }

    @Test
    void requiresAuthentication() throws Exception {
        long before = tickets.count();
        String payload = "{\"title\":\"T\",\"description\":\"D\"}";
        assertThat(post(null, payload).statusCode()).isEqualTo(401);
        assertThat(post("invalid", payload).statusCode()).isEqualTo(401);
        assertThat(tickets.count()).isEqualTo(before);
    }

    @Test
    void rejectsMalformedJsonWithoutWriting() throws Exception {
        long before = tickets.count();
        assertThat(post(authenticate(Role.CUSTOMER), "{").statusCode()).isEqualTo(400);
        assertThat(tickets.count()).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"status\":\"CLOSED\"", "\"createdBy\":\"00000000-0000-0000-0000-000000000001\"",
            "\"assignedTo\":null", "\"priority\":null", "\"priority\":1", "\"priority\":\"URGENT\""})
    void rejectsInvalidOrProtectedFields(String field) throws Exception {
        long before = tickets.count();
        var response = post(authenticate(Role.CUSTOMER), "{\"title\":\"T\",\"description\":\"D\"," + field + "}");
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.headers().firstValue("Content-Type").orElseThrow()).startsWith("application/problem+json");
        assertThat(tickets.count()).isEqualTo(before);
    }

    @Test
    void reportsTextValidationErrorsWithoutWriting() throws Exception {
        long before = tickets.count();
        var response = post(authenticate(Role.AGENT), "{\"title\":\"  \",\"description\":\"" + "a".repeat(5001) + "\"}");
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).contains("\"errors\"", "\"title\"", "\"description\"").doesNotContain("a".repeat(100));
        assertThat(tickets.count()).isEqualTo(before);
    }

    private HttpResponse<String> get(String token, String path) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private Ticket anotherCustomersTicket() {
        other = users.save(new User("Lee", "other@example.org", "test-hash", Role.CUSTOMER));
        return tickets.save(new Ticket("Private", "Details", other, Priority.HIGH));
    }

    @Test
    void scopesBeforeCountingAndPagingAndHidesDetails() throws Exception {
        var token = authenticate(Role.CUSTOMER);
        var own = tickets.save(new Ticket("Mine", "Details", users.findById(creatorId).orElseThrow(), Priority.LOW));
        var hidden = anotherCustomersTicket();
        var first = get(token, "/api/v1/tickets?size=1");
        assertThat(first.statusCode()).isEqualTo(200);
        var page = json.readValue(first.body(), TicketController.TicketPage.class);
        assertThat(page.items()).extracting(TicketResponse::id).containsExactly(own.getId());
        assertThat(page.totalElements()).isOne();
        assertThat(page.totalPages()).isOne();
        var next = get(token, "/api/v1/tickets?page=1&size=1");
        assertThat(json.readValue(next.body(), TicketController.TicketPage.class))
                .isEqualTo(new TicketController.TicketPage(List.of(), 1, 1, 1, 1));
        for (var id : List.of(hidden.getId(), UUID.randomUUID())) {
            var response = get(token, "/api/v1/tickets/" + id);
            assertThat(response.statusCode()).isEqualTo(404);
            assertThat(response.headers().firstValue("Content-Type").orElseThrow())
                    .startsWith("application/problem+json");
            assertThat(json.readTree(response.body()).get("detail").asString()).isEqualTo("Ticket not found.");
        }
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ADMIN", "AGENT"})
    void staffSeeOtherCustomersTickets(Role role) throws Exception {
        var token = authenticate(role);
        var ticket = anotherCustomersTicket();
        var list = get(token, "/api/v1/tickets");
        assertThat(list.statusCode()).isEqualTo(200);
        var page = json.readValue(list.body(), TicketController.TicketPage.class);
        assertThat(page.page()).isZero();
        assertThat(page.size()).isEqualTo(20);
        assertThat(page.items()).extracting(TicketResponse::id).contains(ticket.getId());
        var detail = get(token, "/api/v1/tickets/" + ticket.getId());
        assertThat(detail.statusCode()).isEqualTo(200);
        assertThat(json.readValue(detail.body(), TicketResponse.class).createdBy()).isEqualTo(other.getId());
    }

    @Test
    void rejectsInvalidReadRequests() throws Exception {
        var token = authenticate(Role.CUSTOMER);
        for (var suffix : List.of("/bad", "/1-2-3-4-5", "?page=-1", "?page=2147483647",
                "?size=0", "?size=101", "?size=1&size=2", "?createdBy=other")) {
            assertThat(get(token, "/api/v1/tickets" + suffix).statusCode()).as(suffix).isEqualTo(400);
        }
        assertThat(get(null, "/api/v1/tickets").statusCode()).isEqualTo(401);
        assertThat(get(null, "/api/v1/tickets/" + UUID.randomUUID()).statusCode()).isEqualTo(401);
    }

    private static final String EDIT = """
            {"title":" Revised ","description":" New details "}
            """;

    private HttpResponse<String> put(String token, UUID id, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/tickets/" + id))
                .header("Content-Type", "application/json").PUT(HttpRequest.BodyPublishers.ofString(body));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private TicketResponse stored(UUID id) {
        return TicketResponse.from(tickets.findById(id).orElseThrow());
    }

    private UUID ownTicket() {
        return tickets.save(new Ticket("Original", "Details", users.findById(creatorId).orElseThrow(),
                Priority.CRITICAL)).getId();
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void editsOnlyDetailsAsOpenTicketOwnerOrStaff(Role role) throws Exception {
        var token = authenticate(role);
        UUID id;
        if (role == Role.CUSTOMER) {
            id = ownTicket();
        } else {
            id = anotherCustomersTicket().getId();
            database.update("UPDATE tickets SET status = 'CLOSED', assigned_to = ? WHERE id = ?",
                    role == Role.AGENT ? creatorId : null, id);
        }
        var before = stored(id);
        var result = put(token, id, EDIT);
        assertThat(result.statusCode()).isEqualTo(200);
        var after = json.readValue(result.body(), TicketResponse.class);
        assertThat(after).isEqualTo(stored(id));
        assertThat(after.title()).isEqualTo("Revised");
        assertThat(after.description()).isEqualTo("New details");
        assertThat(after.updatedAt()).isAfter(before.updatedAt());
        assertThat(after).usingRecursiveComparison().ignoringFields("title", "description", "updatedAt")
                .isEqualTo(before);
        assertThat(put(token, id, EDIT).statusCode()).isEqualTo(200);
        assertThat(stored(id)).isEqualTo(after);
    }

    @ParameterizedTest
    @EnumSource(value = TicketStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "OPEN")
    void ownerCannotEditAfterOpen(TicketStatus status) throws Exception {
        var token = authenticate(Role.CUSTOMER);
        var id = ownTicket();
        database.update("UPDATE tickets SET status = ? WHERE id = ?", status.name(), id);
        var before = stored(id);
        assertThat(put(token, id, EDIT).statusCode()).isEqualTo(403);
        assertThat(stored(id)).isEqualTo(before);
    }

    @Test
    void hidesOtherCustomersTicketsOnEdit() throws Exception {
        var token = authenticate(Role.CUSTOMER);
        var id = anotherCustomersTicket().getId();
        var before = stored(id);
        assertThat(put(null, id, EDIT).statusCode()).isEqualTo(401);
        assertThat(put(token, id, EDIT).statusCode()).isEqualTo(404);
        assertThat(put(token, UUID.randomUUID(), EDIT).statusCode()).isEqualTo(404);
        assertThat(stored(id)).isEqualTo(before);
    }

    @Test
    void rejectsIncompleteAndProtectedEditsEvenForAdmins() throws Exception {
        var token = authenticate(Role.ADMIN);
        var id = ownTicket();
        var before = stored(id);
        for (var field : List.of("id", "priority", "status", "createdBy", "assignedTo", "createdAt", "updatedAt")) {
            var body = EDIT.replace("}", ",\"" + field + "\":null}");
            assertThat(put(token, id, body).statusCode()).as(field).isEqualTo(400);
        }
        for (var body : List.of("{\"title\":\"Only\"}", "{\"description\":\"Only\"}", EDIT.replace("Revised", ""))) {
            assertThat(put(token, id, body).statusCode()).isEqualTo(400);
        }
        assertThat(stored(id)).isEqualTo(before);
    }

    private HttpResponse<String> delete(String token, String id) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/tickets/" + id))
                .DELETE();
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private void comment(UUID ticketId, UUID authorId) {
        database.update("INSERT INTO comments (ticket_id, author_id, content) VALUES (?, ?, 'Details')",
                ticketId, authorId);
    }

    private int commentCount(UUID ticketId) {
        return database.queryForObject("SELECT count(*) FROM comments WHERE ticket_id = ?", Integer.class, ticketId);
    }

    @Test
    void adminDeletesOnlySelectedTicketAndItsComments() throws Exception {
        var token = authenticate(Role.ADMIN);
        var target = anotherCustomersTicket().getId();
        var retained = ownTicket();
        comment(target, other.getId());
        comment(target, creatorId);
        comment(retained, creatorId);

        var response = delete(token, target.toString());
        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(response.body()).isEmpty();
        assertThat(tickets.existsById(target)).isFalse();
        assertThat(commentCount(target)).isZero();
        assertThat(tickets.existsById(retained)).isTrue();
        assertThat(commentCount(retained)).isOne();
        assertThat(users.existsById(other.getId())).isTrue();
        assertThat(get(token, "/api/v1/tickets/" + target).statusCode()).isEqualTo(404);
        assertThat(delete(token, target.toString()).statusCode()).isEqualTo(404);
        assertThat(delete(token, "invalid").statusCode()).isEqualTo(400);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"CUSTOMER", "AGENT"})
    void deniesDeletionEvenForTheCreator(Role role) throws Exception {
        var token = authenticate(role);
        var id = ownTicket();
        comment(id, creatorId);
        assertThat(delete(null, id.toString()).statusCode()).isEqualTo(401);
        assertThat(delete(token, id.toString()).statusCode()).isEqualTo(403);
        assertThat(delete(token, UUID.randomUUID().toString()).statusCode()).isEqualTo(403);
        assertThat(tickets.existsById(id)).isTrue();
        assertThat(commentCount(id)).isOne();
    }

    private HttpResponse<String> patch(String token, String path, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/" + path))
                .header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(body));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private UUID agent() {
        other = users.save(new User("Lee", "agent@example.org", "test-hash", Role.AGENT));
        return other.getId();
    }

    private HttpResponse<String> assign(String token, UUID id, UUID target) throws Exception {
        return patch(token, "tickets/" + id + "/assign", "{\"assignedTo\":" + json.writeValueAsString(target) + "}");
    }

    @Test
    void agentCanAssignReplaceAndClearOnAClosedTicket() throws Exception {
        var token = authenticate(Role.AGENT);
        var id = ownTicket();
        database.update("UPDATE tickets SET status = 'CLOSED' WHERE id = ?", id);
        var initial = stored(id);
        var previous = initial;
        for (UUID target : new UUID[]{creatorId, agent(), null}) {
            var response = assign(token, id, target);
            assertThat(response.statusCode()).isEqualTo(200);
            var saved = json.readValue(response.body(), TicketResponse.class);
            assertThat(saved.assignedTo()).isEqualTo(target);
            assertThat(saved.updatedAt()).isAfter(previous.updatedAt());
            assertThat(saved).usingRecursiveComparison().ignoringFields("assignedTo", "updatedAt").isEqualTo(initial);
            var repeat = assign(token, id, target);
            assertThat(repeat.statusCode()).isEqualTo(200);
            assertThat(json.readValue(repeat.body(), TicketResponse.class)).isEqualTo(saved);
            var read = get(token, "/api/v1/tickets/" + id);
            assertThat(json.readValue(read.body(), TicketResponse.class)).isEqualTo(saved);
            previous = saved;
        }
    }

    @Test
    void invalidRequestsCannotClearOrReplaceAnAssignment() throws Exception {
        var token = authenticate(Role.ADMIN);
        var id = ownTicket();
        assertThat(assign(token, id, agent()).statusCode()).isEqualTo(200);
        var before = stored(id);
        for (var body : List.of("{}", "{\"assignedTo\":\"\"}", "{\"assignedTo\":\"1-2-3-4-5\"}",
                "{\"assignedTo\":123}", "{\"assignedTo\":null,\"priority\":\"LOW\"}")) {
            assertThat(patch(token, "tickets/" + id + "/assign", body).statusCode()).as(body).isEqualTo(400);
        }
        assertThat(assign(token, id, creatorId).statusCode()).isEqualTo(409);
        assertThat(assign(token, id, UUID.randomUUID()).statusCode()).isEqualTo(404);
        assertThat(assign(token, UUID.randomUUID(), null).statusCode()).isEqualTo(404);
        assertThat(stored(id)).isEqualTo(before);
    }

    @Test
    void rejectsCustomerAssigneesAndUnauthorizedCallers() throws Exception {
        var token = authenticate(Role.AGENT);
        var id = anotherCustomersTicket().getId();
        var before = stored(id);
        assertThat(assign(token, id, other.getId()).statusCode()).isEqualTo(409);
        assertThat(assign(null, id, creatorId).statusCode()).isEqualTo(401);
        database.update("UPDATE users SET role = 'CUSTOMER' WHERE id = ?", creatorId);
        assertThat(assign(token, id, null).statusCode()).isEqualTo(403);
        assertThat(stored(id)).isEqualTo(before);
    }

    @Test
    void assignmentAndDemotionCannotBothSucceed() throws Exception {
        var token = authenticate(Role.ADMIN);
        var id = ownTicket();
        var target = agent();
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var assignment = pool.submit(() -> {
                start.await();
                return assign(token, id, target).statusCode();
            });
            var demotion = pool.submit(() -> {
                start.await();
                return patch(token, "users/" + target + "/role", "{\"role\":\"CUSTOMER\"}").statusCode();
            });
            assertThat(List.of(assignment.get(), demotion.get())).containsExactlyInAnyOrder(200, 409);
            boolean assigned = assignment.get() == 200;
            assertThat(stored(id).assignedTo()).isEqualTo(assigned ? target : null);
            assertThat(users.findById(target).orElseThrow().getRole()).isEqualTo(assigned ? Role.AGENT : Role.CUSTOMER);
        }
    }

    private HttpResponse<String> status(String token, UUID id, String value) throws Exception {
        return patch(token, "tickets/" + id + "/status", "{\"status\":\"" + value + "\"}");
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"AGENT", "ADMIN"})
    void staffCanCompleteAndReopenAssignedTickets(Role role) throws Exception {
        var token = authenticate(role);
        var id = ownTicket();
        assertThat(assign(token, id, agent()).statusCode()).isEqualTo(200);
        var previous = stored(id);
        for (var next : List.of("IN_PROGRESS", "RESOLVED", "OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED", "OPEN")) {
            var response = status(token, id, next);
            assertThat(response.statusCode()).isEqualTo(200);
            var result = json.readValue(response.body(), TicketResponse.class);
            assertThat(result.status().name()).isEqualTo(next);
            assertThat(result.updatedAt()).isAfter(previous.updatedAt());
            assertThat(result).usingRecursiveComparison().ignoringFields("status", "updatedAt").isEqualTo(previous);
            var repeat = status(token, id, next);
            assertThat(repeat.statusCode()).isEqualTo(200);
            assertThat(json.readValue(repeat.body(), TicketResponse.class)).isEqualTo(result);
            assertThat(stored(id)).isEqualTo(result);
            previous = result;
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"OPEN:RESOLVED", "OPEN:CLOSED", "IN_PROGRESS:OPEN", "IN_PROGRESS:CLOSED",
            "RESOLVED:IN_PROGRESS", "CLOSED:IN_PROGRESS", "CLOSED:RESOLVED"})
    void rejectsForbiddenTransitionsWithoutWriting(String transition) throws Exception {
        var token = authenticate(Role.AGENT);
        var id = ownTicket();
        var states = transition.split(":");
        database.update("UPDATE tickets SET status = ? WHERE id = ?", states[0], id);
        var before = stored(id);
        var response = status(token, id, states[1]);
        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(response.headers().firstValue("Content-Type").orElseThrow()).startsWith("application/problem+json");
        assertThat(stored(id)).isEqualTo(before);
    }

    @Test
    void rejectsMalformedOrUnauthorizedStatusUpdates() throws Exception {
        var token = authenticate(Role.ADMIN);
        var id = ownTicket();
        var before = stored(id);
        for (var body : List.of("{}", "{\"status\":null}", "{\"status\":1}", "{\"status\":\"UNKNOWN\"}",
                "{\"status\":\"in_progress\"}", "{\"status\":\"IN_PROGRESS\",\"assignedTo\":null}")) {
            assertThat(patch(token, "tickets/" + id + "/status", body).statusCode()).as(body).isEqualTo(400);
        }
        assertThat(status(token, UUID.randomUUID(), "IN_PROGRESS").statusCode()).isEqualTo(404);
        assertThat(status(null, id, "IN_PROGRESS").statusCode()).isEqualTo(401);
        database.update("UPDATE users SET role = 'CUSTOMER' WHERE id = ?", creatorId);
        assertThat(status(token, id, "IN_PROGRESS").statusCode()).isEqualTo(403);
        assertThat(stored(id)).isEqualTo(before);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"AGENT", "ADMIN"})
    void staffCanChangePriorityWithoutChangingOtherFields(Role role) throws Exception {
        var token = authenticate(role);
        var id = ownTicket();
        assertThat(assign(token, id, agent()).statusCode()).isEqualTo(200);
        database.update("UPDATE tickets SET status = 'CLOSED' WHERE id = ?", id);
        var previous = stored(id);
        var path = "tickets/" + id + "/priority";
        for (var priority : List.of(Priority.LOW, Priority.MEDIUM, Priority.HIGH, Priority.CRITICAL)) {
            var body = "{\"priority\":\"" + priority + "\"}";
            var response = patch(token, path, body);
            assertThat(response.statusCode()).isEqualTo(200);
            var result = json.readValue(response.body(), TicketResponse.class);
            assertThat(result.priority()).isEqualTo(priority);
            assertThat(result.updatedAt()).isAfter(previous.updatedAt());
            assertThat(result).usingRecursiveComparison().ignoringFields("priority", "updatedAt").isEqualTo(previous);
            assertThat(stored(id)).isEqualTo(result);
            var repeat = patch(token, path, body);
            assertThat(repeat.statusCode()).isEqualTo(200);
            assertThat(json.readValue(repeat.body(), TicketResponse.class)).isEqualTo(result);
            assertThat(stored(id)).isEqualTo(result);
            previous = result;
        }
    }

    @Test
    void rejectsInvalidPriorityWithoutWriting() throws Exception {
        var token = authenticate(Role.AGENT);
        var id = ownTicket();
        var before = stored(id);
        for (var body : List.of("{}", "{\"priority\":null}", "{\"priority\":1}", "{\"priority\":\"URGENT\"}",
                "{\"priority\":\"high\"}", "{\"priority\":\" HIGH \"}", "{\"priority\":\"LOW\",\"status\":\"OPEN\"}")) {
            var response = patch(token, "tickets/" + id + "/priority", body);
            assertThat(response.statusCode()).as(body).isEqualTo(400);
            assertThat(stored(id)).isEqualTo(before);
        }
        assertThat(patch(token, "tickets/" + UUID.randomUUID() + "/priority", "{\"priority\":\"HIGH\"}")
                .statusCode()).isEqualTo(404);
    }

    @Test
    void deniesPriorityChangesEvenForCustomerOwner() throws Exception {
        var token = authenticate(Role.CUSTOMER);
        var id = ownTicket();
        var before = stored(id);
        var path = "tickets/" + id + "/priority";
        var body = "{\"priority\":\"HIGH\"}";
        assertThat(patch(null, path, body).statusCode()).isEqualTo(401);
        assertThat(patch(token, path, body).statusCode()).isEqualTo(403);
        assertThat(stored(id)).isEqualTo(before);
    }

    private TicketController.TicketPage search(String token, String query) throws Exception {
        var response = get(token, "/api/v1/tickets?q=" + query);
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readValue(response.body(), TicketController.TicketPage.class);
    }

    @Test
    void searchesBothFieldsWithinCustomerVisibilityBeforePaging() throws Exception {
        var token = authenticate(Role.CUSTOMER);
        var owner = users.findById(creatorId).orElseThrow();
        var title = tickets.save(new Ticket("View details", "First", owner, Priority.LOW));
        var description = tickets.save(new Ticket("Report", "More DETAILS here", owner, Priority.HIGH));
        tickets.save(new Ticket("Unrelated", "No match", owner, Priority.LOW));
        anotherCustomersTicket();
        var results = search(token, "%20eTaIL%20");
        assertThat(results.items()).extracting(TicketResponse::id)
                .containsExactlyInAnyOrder(title.getId(), description.getId());
        var first = search(token, "etail&size=1");
        assertThat(first.totalElements()).isEqualTo(2);
        assertThat(first.totalPages()).isEqualTo(2);
        assertThat(first.items()).containsExactly(results.items().getFirst());
        assertThat(search(token, "etail&size=1&page=1").items()).containsExactly(results.items().getLast());
        assertThat(search(token, "private")).isEqualTo(new TicketController.TicketPage(List.of(), 0, 20, 0, 0));
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"AGENT", "ADMIN"})
    void staffCanSearchAcrossOwners(Role role) throws Exception {
        var token = authenticate(role);
        var mine = ownTicket();
        var theirs = anotherCustomersTicket();
        assertThat(search(token, "dEtAiLs").items()).extracting(TicketResponse::id)
                .contains(mine, theirs.getId());
    }

    @Test
    void treatsSearchMetacharactersLiterally() throws Exception {
        var token = authenticate(Role.CUSTOMER);
        var owner = users.findById(creatorId).orElseThrow();
        var percent = tickets.save(new Ticket("100% done", "Progress", owner, Priority.LOW));
        var underscore = tickets.save(new Ticket("Error", "code_42", owner, Priority.HIGH));
        assertThat(search(token, "%25").items()).extracting(TicketResponse::id).containsExactly(percent.getId());
        assertThat(search(token, "_").items()).extracting(TicketResponse::id).containsExactly(underscore.getId());
    }

    @Test
    void validatesSearchAfterTrimming() throws Exception {
        var token = authenticate(Role.CUSTOMER);
        assertThat(search(token, "%20" + "x".repeat(100) + "%20").items()).isEmpty();
        for (var term : List.of("", "%20", "x".repeat(101), "one&q=two", "%00")) {
            var response = get(token, "/api/v1/tickets?q=" + term);
            assertThat(response.statusCode()).as(term).isEqualTo(400);
        }
    }

    private TicketController.TicketPage filtered(String token, String query) throws Exception {
        var response = get(token, "/api/v1/tickets?" + query);
        assertThat(response.statusCode()).as(query).isEqualTo(200);
        return json.readValue(response.body(), TicketController.TicketPage.class);
    }

    @Test
    void combinesFiltersBeforeCountingVisibleTickets() throws Exception {
        var token = authenticate(Role.CUSTOMER);
        var owner = users.findById(creatorId).orElseThrow();
        var match = tickets.save(new Ticket("Report", "Details", owner, Priority.HIGH));
        tickets.save(new Ticket("Details", "Report", owner, Priority.LOW));
        tickets.save(new Ticket("Other", "Report", owner, Priority.HIGH));
        var closed = tickets.save(new Ticket("Details", "Report", owner, Priority.HIGH));
        database.update("UPDATE tickets SET status = 'CLOSED' WHERE id = ?", closed.getId());
        anotherCustomersTicket();
        var page = filtered(token, "q=details&priority=HIGH&status=OPEN&assignedTo=unassigned&size=1");
        assertThat(page.items()).extracting(TicketResponse::id).containsExactly(match.getId());
        assertThat(page.totalElements()).isOne();
        assertThat(page.totalPages()).isOne();
        assertThat(filtered(token, "status=CLOSED").items()).extracting(TicketResponse::id)
                .containsExactly(closed.getId());
        assertThat(filtered(token, "priority=LOW").totalElements()).isOne();
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"AGENT", "ADMIN"})
    void staffCanDistinguishAssignedAndUnassignedTickets(Role role) throws Exception {
        var token = authenticate(role);
        var target = role == Role.AGENT ? creatorId : agent();
        var assigned = ownTicket();
        var unassigned = ownTicket();
        assertThat(assign(token, assigned, target).statusCode()).isEqualTo(200);
        var query = "q=original&priority=CRITICAL&status=OPEN&assignedTo=";
        assertThat(filtered(token, query + target).items()).extracting(TicketResponse::id).containsExactly(assigned);
        assertThat(filtered(token, query + "unassigned").items()).extracting(TicketResponse::id)
                .containsExactly(unassigned);
        assertThat(filtered(token, "assignedTo=" + UUID.randomUUID()).totalElements()).isZero();
    }

    @Test
    void rejectsInvalidOrRepeatedFilters() throws Exception {
        var token = authenticate(Role.CUSTOMER);
        for (var query : List.of("status=open", "status=", "status=OPEN&status=OPEN", "priority=URGENT",
                "priority=1", "priority=LOW&priority=HIGH", "assignedTo=", "assignedTo=UNASSIGNED",
                "assignedTo=1-2-3-4-5", "assignedTo=unassigned&assignedTo=unassigned")) {
            var response = get(token, "/api/v1/tickets?" + query);
            assertThat(response.statusCode()).as(query).isEqualTo(400);
            assertThat(json.readTree(response.body()).has("errors")).isTrue();
        }
    }

    @Test
    void usesDatabaseCaseRulesForBothTermAndTitle() throws Exception {
        var token = authenticate(Role.CUSTOMER);
        var owner = users.findById(creatorId).orElseThrow();
        var ticket = tickets.save(new Ticket("ΟΣΑ", "Report", owner, Priority.LOW));
        // Java lowercases the final sigma of this substring differently from PostgreSQL.
        assertThat(search(token, "%CE%9F%CE%A3").items()).extracting(TicketResponse::id)
                .containsExactly(ticket.getId());
    }

    @Test
    void sortsByEachAllowedFieldInBothDirections() throws Exception {
        var token = authenticate(Role.CUSTOMER);
        database.update("""
                INSERT INTO tickets (created_by, title, description, created_at, updated_at) VALUES
                (?, 'Bravo', 'Test', '2026-01-01', '2026-02-03'),
                (?, 'Alpha', 'Test', '2026-01-02', '2026-02-01'),
                (?, 'Charlie', 'Test', '2026-01-03', '2026-02-02')
                """, creatorId, creatorId, creatorId);
        assertThat(filtered(token, "size=100").items()).extracting(TicketResponse::title)
                .containsExactly("Charlie", "Alpha", "Bravo");
        assertSort(token, "createdAt", List.of("Bravo", "Alpha", "Charlie"));
        assertSort(token, "updatedAt", List.of("Alpha", "Charlie", "Bravo"));
        assertSort(token, "title", List.of("Alpha", "Bravo", "Charlie"));
    }

    private void assertSort(String token, String field, List<String> ascending) throws Exception {
        assertThat(filtered(token, "sort=" + field + ",asc").items()).extracting(TicketResponse::title)
                .containsExactlyElementsOf(ascending);
        assertThat(filtered(token, "sort=" + field + ",desc").items()).extracting(TicketResponse::title)
                .containsExactlyElementsOf(ascending.reversed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"createdAt", "updatedAt", "title"})
    void breaksDescendingTiesByAscendingIdAcrossFilteredPages(String field) throws Exception {
        var token = authenticate(Role.CUSTOMER);
        var first = UUID.fromString("00000000-0000-0000-0000-000000000001");
        var second = UUID.fromString("00000000-0000-0000-0000-000000000002");
        database.update("""
                INSERT INTO tickets (id, created_by, title, description, priority) VALUES
                (?, ?, 'Private', 'Details', 'HIGH'), (?, ?, 'Private', 'Details', 'HIGH')
                """, second, creatorId, first, creatorId);
        anotherCustomersTicket();
        ownTicket();
        var query = "q=details&priority=HIGH&sort=" + field + ",desc&size=1";
        var page = filtered(token, query);
        assertThat(page.items()).extracting(TicketResponse::id).containsExactly(first);
        assertThat(filtered(token, query + "&page=1").items()).extracting(TicketResponse::id).containsExactly(second);
        assertThat(filtered(token, query)).isEqualTo(page);
        assertThat(filtered(token, query + "&page=2"))
                .isEqualTo(new TicketController.TicketPage(List.of(), 2, 1, 2, 2));
    }

    @Test
    void rejectsUnsupportedSortsAndInvalidPageBounds() throws Exception {
        var token = authenticate(Role.CUSTOMER);
        for (var query : List.of("sort=", "sort=title", "sort=id,asc", "sort=createdBy.email,asc",
                "sort=priority,desc", "sort=title,ASC", "sort=title,asc,id", "sort=title,asc&sort=title,desc",
                "page=-1", "page=2147483648", "page=2147483647&size=100", "size=0", "size=101")) {
            var response = get(token, "/api/v1/tickets?" + query);
            assertThat(response.statusCode()).as(query).isEqualTo(400);
            assertThat(json.readTree(response.body()).has("errors")).isTrue();
        }
    }
}
