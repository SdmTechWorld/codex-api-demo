package com.sdmtechworld.ticketmanager;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Transactional
class CommentMigrationTest extends PostgresTestSupport {
    private UUID owner;
    private UUID author;
    private UUID ticket;

    @BeforeEach
    void createConversation() {
        owner = jdbc.queryForObject(INSERT_USER + " RETURNING id", UUID.class,
                "Sam", "sam@example.org", "test-hash", "CUSTOMER");
        author = jdbc.queryForObject(INSERT_USER + " RETURNING id", UUID.class,
                "Alex", "alex@example.org", "test-hash", "AGENT");
        ticket = createTicket();
    }

    private UUID createTicket() {
        return jdbc.queryForObject("""
                INSERT INTO tickets (title, description, created_by)
                VALUES ('Dashboard', 'Fails to load', ?) RETURNING id
                """, UUID.class, owner);
    }

    private UUID comment(UUID ticketId, UUID authorId, String content) {
        return jdbc.queryForObject("""
                INSERT INTO comments (ticket_id, author_id, content)
                VALUES (?, ?, ?) RETURNING id
                """, UUID.class, ticketId, authorId, content);
    }

    @Test
    void preservesMultilineContentAndGeneratesIdAndTimestamp() {
        String content = "A\n" + "x".repeat(1998);
        UUID id = comment(ticket, author, content);
        assertThat(id).isNotNull();
        assertThat(jdbc.queryForObject("""
                SELECT content FROM comments
                WHERE id = ? AND ticket_id = ? AND author_id = ? AND created_at IS NOT NULL
                """, String.class, id, ticket, author)).isEqualTo(content);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t\n"})
    void rejectsMissingOrBlankContent(String content) {
        assertThatThrownBy(() -> comment(ticket, author, content))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsOversizedContent() {
        assertThatThrownBy(() -> comment(ticket, author, "x".repeat(2001)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void indexesTicketConversationsByTimeThenId() {
        var indexes = jdbc.queryForList("""
                SELECT indexdef FROM pg_indexes
                WHERE schemaname = current_schema() AND tablename = 'comments'
                """, String.class);
        assertThat(indexes).anyMatch(definition ->
                definition.endsWith("USING btree (ticket_id, created_at, id)"));
    }

    @Test
    void requiresTicket() {
        assertThatThrownBy(() -> comment(null, author, "Reply"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void requiresAuthor() {
        assertThatThrownBy(() -> comment(ticket, null, "Reply"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsUnknownTicket() {
        assertThatThrownBy(() -> comment(UUID.randomUUID(), author, "Reply"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsUnknownAuthor() {
        assertThatThrownBy(() -> comment(ticket, UUID.randomUUID(), "Reply"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void protectsAuthorEvenWhenTheyDoNotOwnTheTicket() {
        comment(ticket, author, "Reply");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM users WHERE id = ?", author))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deletingTicketRemovesOnlyItsConversation() {
        comment(ticket, owner, "Question");
        comment(ticket, author, "Answer");
        UUID retained = comment(createTicket(), author, "Unrelated");
        jdbc.update("DELETE FROM tickets WHERE id = ?", ticket);
        assertThat(jdbc.queryForList("SELECT id FROM comments WHERE author_id IN (?, ?)",
                UUID.class, owner, author)).containsExactly(retained);
    }
}
