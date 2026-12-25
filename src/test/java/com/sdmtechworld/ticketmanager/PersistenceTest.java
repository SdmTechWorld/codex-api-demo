package com.sdmtechworld.ticketmanager;

import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.stream.Stream;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PersistenceTest extends PostgresTestSupport {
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

    @Test
    void upgradingExistingTicketsAddsCommentsAndRerunsWithoutDataLoss() {
        var source = jdbc.getDataSource();
        var previous = Flyway.configure().dataSource(source).defaultSchema("upgrade_test")
                .target("2").load();
        assertThat(previous.migrate().migrationsExecuted).isEqualTo(2);
        var owner = jdbc.queryForObject("""
                INSERT INTO upgrade_test.users (name, email, password_hash, role)
                VALUES ('Owner', 'owner@example.org', 'test-hash', 'CUSTOMER') RETURNING id
                """, UUID.class);
        var ticket = jdbc.queryForObject("""
                INSERT INTO upgrade_test.tickets (title, description, created_by)
                VALUES ('Existing ticket', 'Before upgrade', ?) RETURNING id
                """, UUID.class, owner);

        var current = Flyway.configure().dataSource(source).defaultSchema("upgrade_test").load();
        assertThat(current.migrate().migrationsExecuted).isPositive();
        var comment = jdbc.queryForObject("""
                INSERT INTO upgrade_test.comments (ticket_id, author_id, content)
                VALUES (?, ?, 'After upgrade') RETURNING id
                """, UUID.class, ticket, owner);
        current.validate();
        assertThat(current.migrate().migrationsExecuted).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT c.content FROM upgrade_test.comments c
                JOIN upgrade_test.tickets t ON t.id = c.ticket_id
                JOIN upgrade_test.users u ON u.id = t.created_by
                WHERE c.id = ? AND t.id = ? AND u.id = ? AND c.author_id = u.id
                  AND t.title = 'Existing ticket' AND t.description = 'Before upgrade'
                  AND u.email = 'owner@example.org'
                """, String.class, comment, ticket, owner)).isEqualTo("After upgrade");
    }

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
}
