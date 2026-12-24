package com.sdmtechworld.ticketmanager;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Transactional
class TicketMigrationTest extends PostgresTestSupport {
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
    void acceptsMaximumTextLengths() {
        UUID id = insertTicket(creator, null);
        assertThat(jdbc.update("UPDATE tickets SET title = ?, description = ? WHERE id = ?",
                "t".repeat(150), "d".repeat(5000), id)).isOne();
    }

    @ParameterizedTest
    @CsvSource({"0,1", "151,1", "1,0", "1,5001"})
    void rejectsInvalidTextLengths(int titleLength, int descriptionLength) {
        UUID id = insertTicket(creator, null);
        assertThatThrownBy(() -> jdbc.update("UPDATE tickets SET title = ?, description = ? WHERE id = ?",
                "t".repeat(titleLength), "d".repeat(descriptionLength), id))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsUnknownCreator() {
        assertThatThrownBy(() -> insertTicket(UUID.randomUUID(), null))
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
