package com.sdmtechworld.ticketmanager;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Import(PostgresTestSupport.Database.class)
@SpringBootTest(properties = {
        "spring.profiles.active=test",
        "spring.flyway.locations=classpath:db/migration,classpath:probe"
})
abstract class PostgresTestSupport {
    @TestConfiguration(proxyBeanMethods = false)
    static class Database {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:17.12-alpine");
        }
    }

    @Autowired
    JdbcTemplate jdbc;

    static final String INSERT_USER = """
            INSERT INTO users (name, email, password_hash, role)
            VALUES (?, ?, ?, ?)
            """;
}
