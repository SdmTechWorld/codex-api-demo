package com.sdmtechworld.ticketmanager;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.sdmtechworld.ticketmanager.user.AdminBootstrap;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.profiles.active=test", "spring.application.name=ticket-lifecycle-test"})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class TicketLifecycleTest extends PostgresTestSupport {
    @LocalServerPort
    private int port;
    @Autowired
    private JsonMapper json;
    @Autowired
    private TransactionTemplate transactions;
    @Autowired
    private Validator validator;

    private final String password = UUID.randomUUID().toString();

    @Test
    void customerAndAgentExchangeCommentsAndReopenTheSameTicket() throws Exception {
        new AdminBootstrap(jdbc, transactions, validator)
                .create("Admin", "admin@example.org", password.toCharArray());
        try (var client = HttpClient.newHttpClient()) {
            var api = new Api(client);
            var admin = api.login("admin");
            var ownerId = api.register("owner");
            var owner = api.login("owner");
            api.register("other");
            var other = api.login("other");
            var agentId = api.register("agent");
            var promoted = api.patch(admin, "/users/" + agentId + "/role", "role", "AGENT");
            assertThat(promoted.get("role").asString()).isEqualTo("AGENT");
            var agent = api.login("agent");

            var ticket = api.request(owner, "POST", "/tickets", Map.of("title", "Dashboard unavailable",
                    "description", "The dashboard returns HTTP 500.", "priority", "HIGH"), 201);
            var id = ticket.get("id").asString();
            var path = "/tickets/" + id;
            var comments = path + "/comments";
            assertThat(ticket.get("createdBy").asString()).isEqualTo(ownerId);
            assertThat(ticket.get("status").asString()).isEqualTo("OPEN");
            assertThat(ticket.get("assignedTo").isNull()).isTrue();
            api.dashboard(agent, agentId, "OPEN", 1, 0);
            api.request(other, "GET", path, null, 404);
            api.request(other, "POST", comments, Map.of("content", "Hidden ticket"), 404);

            var assigned = api.patch(agent, path + "/assign", "assignedTo", agentId);
            assertThat(assigned.get("assignedTo").asString()).isEqualTo(agentId);
            var status = path + "/status";
            api.patch(agent, status, "status", "IN_PROGRESS");
            api.dashboard(agent, agentId, "IN_PROGRESS", 0, 1);
            var question = api.comment(agent, comments, agentId, "Does signing in again help?");
            var reply = api.comment(owner, comments, ownerId, "No, it still fails.");

            api.patch(agent, status, "status", "RESOLVED");
            api.dashboard(agent, agentId, "RESOLVED", 0, 0);
            api.patch(agent, status, "status", "CLOSED");
            api.dashboard(agent, agentId, "CLOSED", 0, 0);
            api.patch(agent, status, "status", "OPEN");
            api.dashboard(agent, agentId, "OPEN", 0, 1);

            var reopened = api.get(owner, path);
            assertThat(reopened.get("id").asString()).isEqualTo(id);
            assertThat(reopened.get("status").asString()).isEqualTo("OPEN");
            assertThat(reopened.get("assignedTo").asString()).isEqualTo(agentId);
            var history = api.get(owner, comments);
            assertThat(history.get("totalElements").asInt()).isEqualTo(2);
            assertThat(history.get("items").get(0)).isEqualTo(question);
            assertThat(history.get("items").get(1)).isEqualTo(reply);
        }
    }

    @Test
    void demotionImmediatelyRestoresOwnerOnlyVisibilityForAnExistingToken() throws Exception {
        new AdminBootstrap(jdbc, transactions, validator)
                .create("Admin", "admin@example.org", password.toCharArray());
        try (var client = HttpClient.newHttpClient()) {
            var api = new Api(client);
            var admin = api.login("admin");
            var ownerId = api.register("owner");
            var owner = api.login("owner");
            var candidateId = api.register("candidate");
            var rolePath = "/users/" + candidateId + "/role";
            api.patch(admin, rolePath, "role", "AGENT");
            var candidate = api.login("candidate");

            var details = Map.of("title", "Shared search term", "description", "Private details");
            var ticket = api.request(owner, "POST", "/tickets", details, 201);
            var own = api.request(candidate, "POST", "/tickets", details, 201);
            var path = "/tickets/" + ticket.get("id").asString();
            var comments = path + "/comments";
            var original = api.comment(owner, comments, ownerId, "Private message");
            var search = "/tickets?q=shared&size=1";
            assertThat(api.get(candidate, search).get("totalElements").asInt()).isEqualTo(2);
            assertThat(api.get(candidate, comments).at("/items/0")).isEqualTo(original);

            for (var token : new String[] {owner, candidate}) {
                api.request(token, "GET", "/users", null, 403);
                api.request(token, "PATCH", rolePath, Map.of("role", "ADMIN"), 403);
                api.request(token, "DELETE", path, null, 403);
            }
            api.patch(admin, rolePath, "role", "CUSTOMER");
            assertThat(api.get(candidate, "/auth/me").get("role").asString()).isEqualTo("CUSTOMER");
            api.request(candidate, "GET", "/dashboard/stats", null, 403);
            api.request(candidate, "GET", path, null, 404);
            api.request(candidate, "PUT", path, Map.of("title", "Changed", "description", "Changed"), 404);
            api.request(candidate, "GET", comments, null, 404);
            api.request(candidate, "POST", comments, Map.of("content", "Changed"), 404);
            api.request(owner, "PATCH", path + "/priority", Map.of("priority", "HIGH"), 403);
            api.request(owner, "PATCH", path + "/status", Map.of("status", "IN_PROGRESS"), 403);

            var visible = api.get(candidate, search);
            assertThat(visible.get("totalElements").asInt()).isOne();
            assertThat(visible.get("totalPages").asInt()).isOne();
            assertThat(visible.at("/items/0")).isEqualTo(own);
            assertThat(api.get(candidate, search + "&page=1").get("items").size()).isZero();
            assertThat(api.get(owner, path)).isEqualTo(ticket);
            var history = api.get(owner, comments);
            assertThat(history.get("totalElements").asInt()).isOne();
            assertThat(history.at("/items/0")).isEqualTo(original);
        }
    }

    private class Api {
        private final HttpClient client;

        Api(HttpClient client) {
            this.client = client;
        }

        String register(String name) throws Exception {
            var user = request(null, "POST", "/auth/register", Map.of("name", name,
                    "email", name + "@example.org", "password", password), 201);
            assertThat(user.get("role").asString()).isEqualTo("CUSTOMER");
            return user.get("id").asString();
        }

        String login(String name) throws Exception {
            return request(null, "POST", "/auth/login", Map.of("email", name + "@example.org",
                    "password", password), 200).get("accessToken").asString();
        }

        JsonNode comment(String token, String path, String author, String content) throws Exception {
            var comment = request(token, "POST", path, Map.of("content", content), 201);
            assertThat(comment.get("authorId").asString()).isEqualTo(author);
            assertThat(comment.get("content").asString()).isEqualTo(content);
            return comment;
        }

        void dashboard(String token, String agentId, String status, int unassigned, int active) throws Exception {
            var stats = get(token, "/dashboard/stats");
            assertThat(stats.get("total").asInt()).isOne();
            assertThat(stats.get("byStatus").get(status).asInt()).as(status).isOne();
            assertThat(stats.at("/byPriority/HIGH").asInt()).isOne();
            assertThat(stats.get("unassignedActive").asInt()).isEqualTo(unassigned);
            assertThat(stats.get("workloads").size()).isOne();
            assertThat(stats.at("/workloads/0/agentId").asString()).isEqualTo(agentId);
            assertThat(stats.at("/workloads/0/active").asInt()).isEqualTo(active);
        }

        JsonNode get(String token, String path) throws Exception {
            return request(token, "GET", path, null, 200);
        }

        JsonNode patch(String token, String path, String field, String value) throws Exception {
            return request(token, "PATCH", path, Map.of(field, value), 200);
        }

        JsonNode request(String token, String method, String path, Map<String, String> body, int expected)
                throws Exception {
            var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + path));
            if (token != null) {
                builder.header("Authorization", "Bearer " + token);
            }
            if (body != null) {
                builder.header("Content-Type", "application/json");
            }
            builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
            var response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).as("%s %s", method, path).isEqualTo(expected);
            return json.readTree(response.body());
        }
    }
}
