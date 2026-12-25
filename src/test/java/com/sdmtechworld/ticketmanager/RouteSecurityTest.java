package com.sdmtechworld.ticketmanager;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

import com.sdmtechworld.ticketmanager.security.JwtConfiguration;

import static org.assertj.core.api.Assertions.assertThat;

@Import(RouteSecurityTest.Probes.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.profiles.active=test")
class RouteSecurityTest extends PostgresTestSupport {
    // Exercise role checks independently of future dashboard and user controllers.
    @TestConfiguration(proxyBeanMethods = false)
    @RestController
    static class Probes {
        @GetMapping("/api/v1/failure-probe")
        String failure() {
            throw new IllegalStateException("SELECT password_hash FROM users WHERE secret = sensitive-marker");
        }

        @GetMapping({"/api/v1/dashboard/probe", "/api/v1/users/probe"})
        String permitted() {
            return "allowed";
        }
    }

    private static final String ME = "/api/v1/auth/me";
    private static final String EMAIL = "profile@example.org";
    private final HttpClient client = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;
    @Autowired
    private JsonMapper json;
    @Autowired
    private JwtEncoder encoder;

    @AfterEach
    void cleanup() {
        client.close();
        jdbc.update("DELETE FROM users WHERE email = ?", EMAIL);
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        var response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.headers().firstValue("Set-Cookie")).isEmpty();
        return response;
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        return send(request(path).header("Authorization", "Bearer " + token));
    }

    private HttpResponse<String> post(String path, Map<String, String> body) throws Exception {
        return send(request("/api/v1/auth/" + path).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))));
    }

    private void assertProblem(HttpResponse<String> response, int status, String path) {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.headers().firstValue("Content-Type").orElseThrow()).startsWith("application/problem+json");
        var body = json.readTree(response.body());
        assertThat(body.get("type").asString()).isEqualTo("about:blank");
        assertThat(body.get("title").asString()).isNotBlank();
        assertThat(body.get("status").asInt()).isEqualTo(status);
        assertThat(body.get("detail").asString()).isNotBlank();
        assertThat(body.get("instance").asString()).isEqualTo(path);
        assertThat(response.body()).doesNotContain("sensitive-marker", "SELECT", "password_hash", "Exception", "trace");
    }

    @Test
    void securityAndMvcReturnSafeProblemDetails() throws Exception {
        assertProblem(send(request(ME)), 401, ME);
        var account = Map.of("name", "Sam", "email", EMAIL, "password", "sensitive-marker");
        assertThat(post("register", account).statusCode()).isEqualTo(201);
        assertProblem(post("register", account), 409, "/api/v1/auth/register");
        var login = post("login", Map.of("email", EMAIL, "password", "sensitive-marker"));
        var token = json.readTree(login.body()).get("accessToken").asString();
        assertProblem(get("/api/v1/users", token), 403, "/api/v1/users");
        assertProblem(get("/api/v1/tickets?size=0", token), 400, "/api/v1/tickets");
        assertProblem(get("/api/v1/missing", token), 404, "/api/v1/missing");
        assertProblem(get("/api/v1/failure-probe?secret=sensitive-marker", token), 500, "/api/v1/failure-probe");
        var method = send(request(ME).header("Authorization", "Bearer " + token).DELETE());
        assertProblem(method, 405, ME);
        assertThat(method.headers().firstValue("Allow").orElseThrow()).contains("GET");
    }

    private void assertUnauthorized(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue("WWW-Authenticate")).contains("Bearer");
        assertThat(response.headers().firstValue("Content-Type").orElseThrow()).startsWith("application/problem+json");
        assertThat(json.readTree(response.body()).get("status").asInt()).isEqualTo(401);
    }

    @Test
    void publicHealthAndProtectedBusinessRoutes() throws Exception {
        assertThat(send(request("/actuator/health/readiness")).statusCode()).isEqualTo(200);
        assertUnauthorized(send(request(ME)));
        assertUnauthorized(send(request("/api/v1/tickets")));
        assertUnauthorized(get(ME, "invalid"));
        assertUnauthorized(send(request(ME).header("Authorization", "Basic dGVzdA==")));
    }

    @Test
    void currentProfileAndAuthorityFollowTheDatabase() throws Exception {
        String password = "profile test password";
        var registration = post("register", Map.of("email", EMAIL, "password", password, "name", "Sam"));
        assertThat(registration.statusCode()).isEqualTo(201);
        var login = post("login", Map.of("email", EMAIL, "password", password));
        String token = json.readTree(login.body()).get("accessToken").asString();
        for (var path : List.of("/v3/api-docs", "/swagger-ui/index.html", "/v3/api-docs/swagger-config")) {
            assertThat(get(path, token).statusCode()).as(path).isEqualTo(403);
        }
        var me = get(ME, token);
        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(json.readTree(me.body())).isEqualTo(json.readTree(registration.body()));
        assertThat(me.body()).doesNotContain("password", "hash", token);
        var denied = get("/api/v1/users", token);
        assertThat(denied.statusCode()).isEqualTo(403);
        assertThat(json.readTree(denied.body()).get("status").asInt()).isEqualTo(403);
        assertThat(denied.headers().firstValue("Content-Type").orElseThrow()).startsWith("application/problem+json");
        assertThat(get("/api/v1/dashboard/probe", token).statusCode()).isEqualTo(403);
        jdbc.update("UPDATE users SET role = 'AGENT' WHERE email = ?", EMAIL);
        assertThat(json.readTree(get(ME, token).body()).get("role").asString()).isEqualTo("AGENT");
        assertThat(get("/api/v1/users", token).statusCode()).isEqualTo(403);
        assertThat(get("/api/v1/dashboard/probe", token).statusCode()).isEqualTo(200);
        jdbc.update("UPDATE users SET role = 'ADMIN' WHERE email = ?", EMAIL);
        assertThat(get("/api/v1/users/probe", token).statusCode()).isEqualTo(200);
        jdbc.update("UPDATE users SET role = 'CUSTOMER' WHERE email = ?", EMAIL);
        assertThat(get("/api/v1/users/probe", token).statusCode()).isEqualTo(403);
        jdbc.update("DELETE FROM users WHERE email = ?", EMAIL);
        assertUnauthorized(get(ME, token));
        assertUnauthorized(send(request(ME)));
    }

    @Test
    void rejectsExpiredWrongAudienceAndWrongSignatureForExistingUser() throws Exception {
        String id = jdbc.queryForObject(INSERT_USER + " RETURNING id::text", String.class,
                "Sam", EMAIL, "hash", "CUSTOMER");
        var header = JwsHeader.with(JwtConfiguration.ALGORITHM).build();
        var now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer(JwtConfiguration.ISSUER).subject(id)
                .audience(List.of(JwtConfiguration.AUDIENCE)).issuedAt(now.minusSeconds(60))
                .expiresAt(now.plusSeconds(60)).build();
        var valid = JwtEncoderParameters.from(header, claims);
        assertThat(get(ME, encoder.encode(valid).getTokenValue()).statusCode()).isEqualTo(200);
        for (var invalid : List.of(JwtClaimsSet.from(claims).expiresAt(now.minusSeconds(1)).build(),
                JwtClaimsSet.from(claims).audience(List.of("other")).build())) {
            var token = encoder.encode(JwtEncoderParameters.from(header, invalid)).getTokenValue();
            assertUnauthorized(get(ME, token));
        }
        var otherKey = new SecretKeySpec(new SecureRandom().generateSeed(32), "HmacSHA256");
        var other = NimbusJwtEncoder.withSecretKey(otherKey).algorithm(JwtConfiguration.ALGORITHM).build();
        assertUnauthorized(get(ME, other.encode(valid).getTokenValue()));
    }
}
