package com.sdmtechworld.ticketmanager;

import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.stream.Stream;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Import(PersistenceTest.Database.class)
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
        record Generated(UUID id, OffsetDateTime createdAt) {}
        var generated = jdbc.queryForObject(INSERT_USER + " RETURNING id, created_at",
                (rs, row) -> new Generated(rs.getObject("id", UUID.class),
                        rs.getObject("created_at", OffsetDateTime.class)),
                "N".repeat(100), "a".repeat(242) + "@example.org", "test-hash", role);
        assertThat(generated.id()).isNotNull();
        assertThat(generated.createdAt()).isNotNull();
    }

    @Test
    @Transactional
    void rejectsDuplicateEmailAcrossRoles() {
        jdbc.update(INSERT_USER, "Sam", "sam@example.org", "test-hash", "CUSTOMER");
        assertThatThrownBy(() -> jdbc.update(INSERT_USER, "Alex", "sam@example.org", "other-hash", "AGENT"))
                .isInstanceOf(DuplicateKeyException.class);
    }

    static Stream<Arguments> invalidUsers() {
        String email = "sam@example.org";
        return Stream.of(
                Arguments.of("Sam", "Sam@example.org", "hash", "CUSTOMER"),
                Arguments.of("Sam", " " + email, "hash", "CUSTOMER"),
                Arguments.of("Sam", email + "\t", "hash", "CUSTOMER"),
                Arguments.of("Sam", "", "hash", "CUSTOMER"),
                Arguments.of("Sam", "a".repeat(243) + "@example.org", "hash", "CUSTOMER"),
                Arguments.of("Sam", email, "hash", "OWNER"),
                Arguments.of("Sam", email, "  ", "CUSTOMER"),
                Arguments.of("Sam", email, null, "CUSTOMER"),
                Arguments.of("\t", email, "hash", "CUSTOMER"),
                Arguments.of("N".repeat(101), email, "hash", "CUSTOMER"));
    }

    @ParameterizedTest
    @MethodSource("invalidUsers")
    @Transactional
    void rejectsInvalidUser(String name, String email, String hash, String role) {
        assertThatThrownBy(() -> jdbc.update(INSERT_USER, name, email, hash, role))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Nested
    @Transactional
    class Tickets {
        private UUID creator;

        @BeforeEach
        void createCustomer() {
            creator = jdbc.queryForObject(INSERT_USER + " RETURNING id", UUID.class,
                    "Sam", "sam@example.org", "test-hash", "CUSTOMER");
        }

        private UUID insertTicket(UUID owner, UUID assignee) {
            return jdbc.queryForObject("""
                    INSERT INTO tickets (title, description, created_by, assigned_to)
                    VALUES ('Dashboard', 'Fails to load', ?, ?) RETURNING id
                    """, UUID.class, owner, assignee);
        }

        @Test
        void defaultsToOpenMediumAndUnassigned() {
            UUID id = insertTicket(creator, null);
            assertThat(id).isNotNull();
            assertThat(jdbc.queryForObject("""
                    SELECT status = 'OPEN' AND priority = 'MEDIUM' AND assigned_to IS NULL
                        AND created_at = updated_at AND created_by = ?
                    FROM tickets WHERE id = ?
                    """, Boolean.class, creator, id)).isTrue();
        }

        @ParameterizedTest
        @CsvSource({"OPEN,LOW", "IN_PROGRESS,MEDIUM", "RESOLVED,HIGH", "CLOSED,CRITICAL"})
        void timestampsChangeOnlyOnEdits(String status, String priority) {
            UUID id = insertTicket(creator, null);
            String edit = "UPDATE tickets SET status = ?, priority = ? WHERE id = ? RETURNING updated_at";
            var changed = jdbc.queryForObject(edit, OffsetDateTime.class, status, priority, id);
            assertThat(changed).isAfter(jdbc.queryForObject(
                    "SELECT created_at FROM tickets WHERE id = ?", OffsetDateTime.class, id));
            assertThat(jdbc.queryForObject(edit, OffsetDateTime.class, status, priority, id)).isEqualTo(changed);
        }

        @ParameterizedTest
        @CsvSource({"UNKNOWN,LOW", "OPEN,URGENT"})
        void rejectsUnknownWorkflowValues(String status, String priority) {
            UUID id = insertTicket(creator, null);
            assertThatThrownBy(() -> jdbc.update("UPDATE tickets SET status = ?, priority = ? WHERE id = ?",
                    status, priority, id)).isInstanceOf(DataIntegrityViolationException.class);
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        void preventsDeletingReferencedUsers(boolean deleteCreator) {
            UUID agent = jdbc.queryForObject(INSERT_USER + " RETURNING id", UUID.class,
                    "Alex", "alex@example.org", "test-hash", "AGENT");
            insertTicket(creator, agent);
            assertThatThrownBy(() -> jdbc.update("DELETE FROM users WHERE id = ?", deleteCreator ? creator : agent))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        void rejectsMissingCreator() {
            assertThatThrownBy(() -> insertTicket(null, null)).isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        void rejectsUnknownAssignee() {
            assertThatThrownBy(() -> insertTicket(creator, UUID.randomUUID()))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }
}
