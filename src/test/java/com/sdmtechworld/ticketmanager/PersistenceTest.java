package com.sdmtechworld.ticketmanager;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {
        "spring.profiles.active=test",
        "spring.flyway.locations=classpath:db/migration,classpath:probe"
})
class PersistenceTest {
    @TestConfiguration(proxyBeanMethods = false)
    static class Database {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:17.12-alpine");
        }
    }

    @PersistenceContext
    private EntityManager entityManager;

    @Test
    void migrationsRunOnceAndJpaReadsPersistedData(@Autowired Flyway flyway) {
        assertThat(entityManager.createNativeQuery("select id from persistence_probe")
                .getSingleResult()).isEqualTo(42);
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        assertThat(entityManager.createNativeQuery("select id from persistence_probe")
                .getSingleResult()).isEqualTo(42);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private static final String INSERT_USER = """
            INSERT INTO users (name, email, password_hash, role)
            VALUES (?, ?, ?, ?)
            """;

    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "AGENT", "ADMIN"})
    @Transactional
    void generatesUserIdAndCreationTime(String role) {
        jdbc.update(INSERT_USER, "Sam", "sam@example.org", "test-hash", role);
        jdbc.queryForObject("SELECT id, created_at FROM users WHERE email = ?", (rs, row) -> {
            assertThat(rs.getObject("id", UUID.class)).isNotNull();
            assertThat(rs.getObject("created_at", OffsetDateTime.class)).isNotNull();
            return rs.getRow();
        }, "sam@example.org");
    }

    @Test
    @Transactional
    void rejectsDuplicateEmailAcrossRoles() {
        jdbc.update(INSERT_USER, "Sam", "sam@example.org", "test-hash", "CUSTOMER");
        assertThatThrownBy(() -> jdbc.update(INSERT_USER, "Alex", "sam@example.org", "other-hash", "AGENT"))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Sam@example.org", " sam@example.org", "sam@example.org\t", ""})
    @Transactional
    void requiresNormalizedEmail(String email) {
        assertThatThrownBy(() -> jdbc.update(INSERT_USER, "Sam", email, "test-hash", "CUSTOMER"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @Transactional
    void rejectsUnknownRole() {
        assertThatThrownBy(() -> jdbc.update(INSERT_USER, "Sam", "sam@example.org", "test-hash", "OWNER"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
