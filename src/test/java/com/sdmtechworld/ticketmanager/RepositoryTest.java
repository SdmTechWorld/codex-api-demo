package com.sdmtechworld.ticketmanager;

import java.util.Comparator;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import com.sdmtechworld.ticketmanager.comment.Comment;
import com.sdmtechworld.ticketmanager.comment.CommentRepository;
import com.sdmtechworld.ticketmanager.ticket.Priority;
import com.sdmtechworld.ticketmanager.ticket.Ticket;
import com.sdmtechworld.ticketmanager.ticket.TicketRepository;
import com.sdmtechworld.ticketmanager.ticket.TicketStatus;
import com.sdmtechworld.ticketmanager.user.Role;
import com.sdmtechworld.ticketmanager.user.User;
import com.sdmtechworld.ticketmanager.user.UserRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RepositoryTest extends PostgresTestSupport {
    @Autowired
    private UserRepository users;

    @Autowired
    private TicketRepository tickets;

    @Autowired
    private CommentRepository comments;

    @PersistenceContext
    private EntityManager entityManager;

    @Test
    @Transactional
    void reloadsCreatorAndAssigneeAndRefreshesGeneratedTimestamps() {
        var owner = users.save(new User("Sam", "sam@example.org", "hash", Role.CUSTOMER));
        var agent = users.save(new User("Alex", "alex@example.org", "hash", Role.AGENT));
        var ticket = tickets.saveAndFlush(new Ticket("Login", "Timeout", owner, null));
        assertThat(ticket.getAssignedTo()).isNull();
        assertThat(ticket.getCreatedAt()).isNotNull().isEqualTo(ticket.getUpdatedAt());
        ticket.assignTo(agent);
        tickets.flush();
        assertThat(ticket.getUpdatedAt()).isAfter(ticket.getCreatedAt());
        tickets.saveAndFlush(new Ticket("Other", "Unrelated", agent, Priority.HIGH));
        entityManager.clear();

        var customer = users.findByEmail("sam@example.org").orElseThrow();
        assertThat(customer.getCreatedAt()).isNotNull();
        assertThat(customer.getRole()).isEqualTo(Role.CUSTOMER);
        var page = tickets.findByCreatedById(customer.getId(), PageRequest.of(0, 10));
        assertThat(page.getTotalElements()).isOne();
        var loaded = page.getContent().getFirst();
        assertThat(loaded.getCreatedBy().getId()).isEqualTo(owner.getId());
        assertThat(loaded.getAssignedTo().getRole()).isEqualTo(Role.AGENT);
        assertThat(loaded.getStatus()).isEqualTo(TicketStatus.OPEN);
        assertThat(loaded.getPriority()).isEqualTo(Priority.MEDIUM);
    }

    @Test
    @Transactional
    void pagesCommentsByTicketWithStableOrderForEqualTimestamps() {
        var owner = users.save(new User("Sam", "sam@example.org", "hash", Role.CUSTOMER));
        var agent = users.save(new User("Alex", "alex@example.org", "hash", Role.AGENT));
        var ticket = tickets.save(new Ticket("Login", "Timeout", owner, Priority.HIGH));
        var other = tickets.save(new Ticket("Other", "Unrelated", owner, Priority.LOW));
        comments.save(new Comment(other, agent, "Unrelated"));
        var a = comments.save(new Comment(ticket, owner, "Question"));
        var b = comments.saveAndFlush(new Comment(ticket, agent, "Answer"));
        assertThat(a.getCreatedAt()).isNotNull().isEqualTo(b.getCreatedAt());
        entityManager.clear();

        var page = comments.findByTicketIdOrderByCreatedAtAscIdAsc(ticket.getId(), PageRequest.of(0, 2));
        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).extracting(Comment::getId)
                .containsExactlyInAnyOrder(a.getId(), b.getId())
                .isSortedAccordingTo(Comparator.comparing(Object::toString));
        var reply = comments.findById(b.getId()).orElseThrow();
        assertThat(reply.getTicket().getPriority()).isEqualTo(Priority.HIGH);
        assertThat(reply.getAuthor().getId()).isEqualTo(agent.getId());
        tickets.deleteById(ticket.getId());
        tickets.flush();
        entityManager.clear();
        assertThat(comments.existsById(b.getId())).isFalse();
        assertThat(users.existsById(agent.getId())).isTrue();
    }

    @Test
    void excludesPasswordHashFromJson(@Autowired JsonMapper mapper) {
        var user = new User("Sam", "sam@example.org", "private-hash", Role.CUSTOMER);
        assertThat(mapper.writeValueAsString(user)).contains("sam@example.org")
                .doesNotContain("passwordHash", "private-hash");
    }

    @Test
    void failedCommentRollsBackUserAndTicket(@Autowired TransactionTemplate transactions) {
        long initialTicketCount = tickets.count();
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            var owner = users.save(new User("Sam", "rollback@example.org", "hash", Role.CUSTOMER));
            var ticket = tickets.saveAndFlush(new Ticket("Login", "Timeout", owner, Priority.LOW));
            comments.saveAndFlush(new Comment(ticket, owner, "  "));
        })).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(users.findByEmail("rollback@example.org")).isEmpty();
        assertThat(tickets.count()).isEqualTo(initialTicketCount);
    }
}
