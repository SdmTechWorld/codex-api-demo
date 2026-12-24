package com.sdmtechworld.ticketmanager;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.web.client.RestClient;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.profiles.active=default")
class HealthTest {
    @Test
    void reportsUp(@LocalServerPort int port) {
        var health = RestClient.create().get()
                .uri("http://localhost:{port}/actuator/health", port)
                .retrieve().body(Map.class);
        assertEquals("UP", health.get("status"));
    }
}
