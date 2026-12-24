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
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import tools.jackson.databind.json.JsonMapper;

import com.sdmtechworld.ticketmanager.security.JwtConfiguration;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.profiles.active=test")
class RouteSecurityTest extends PostgresTestSupport {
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
        var me = get(ME, token);
        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(json.readTree(me.body())).isEqualTo(json.readTree(registration.body()));
        assertThat(me.body()).doesNotContain("password", "hash", token);
        var denied = get("/api/v1/users", token);
        assertThat(denied.statusCode()).isEqualTo(403);
        assertThat(json.readTree(denied.body()).get("status").asInt()).isEqualTo(403);
        jdbc.update("UPDATE users SET role = 'AGENT' WHERE email = ?", EMAIL);
        assertThat(json.readTree(get(ME, token).body()).get("role").asString()).isEqualTo("AGENT");
        assertThat(get("/api/v1/users", token).statusCode()).isEqualTo(403);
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
