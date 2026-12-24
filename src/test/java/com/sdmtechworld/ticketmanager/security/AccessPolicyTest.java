package com.sdmtechworld.ticketmanager.security;

import java.util.EnumSet;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.sdmtechworld.ticketmanager.security.AccessPolicy.Action;
import com.sdmtechworld.ticketmanager.ticket.Ticket;
import com.sdmtechworld.ticketmanager.ticket.TicketStatus;
import com.sdmtechworld.ticketmanager.user.Role;
import com.sdmtechworld.ticketmanager.user.User;

import static com.sdmtechworld.ticketmanager.security.AccessPolicy.Action.ADD_COMMENT;
import static com.sdmtechworld.ticketmanager.security.AccessPolicy.Action.CHANGE_ROLE;
import static com.sdmtechworld.ticketmanager.security.AccessPolicy.Action.CREATE_TICKET;
import static com.sdmtechworld.ticketmanager.security.AccessPolicy.Action.DELETE_TICKET;
import static com.sdmtechworld.ticketmanager.security.AccessPolicy.Action.EDIT_DETAILS;
import static com.sdmtechworld.ticketmanager.security.AccessPolicy.Action.LIST_USERS;
import static com.sdmtechworld.ticketmanager.security.AccessPolicy.Action.READ_COMMENTS;
import static com.sdmtechworld.ticketmanager.security.AccessPolicy.Action.READ_OWN_PROFILE;
import static com.sdmtechworld.ticketmanager.security.AccessPolicy.Action.READ_TICKET;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccessPolicyTest {
    private User actor(Role role) {
        var user = new User("Sam", "sam@example.org", "hash", role);
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        return user;
    }

    private EnumSet<Action> permissions(User actor, Ticket ticket) {
        var actions = EnumSet.allOf(Action.class);
        actions.removeIf(action -> !AccessPolicy.allows(actor, action, ticket));
        return actions;
    }

    @Test
    void permissionsFollowRoleAndCreator() {
        var customer = actor(Role.CUSTOMER);
        var ticket = new Ticket("Login", "Timeout", customer, null);
        assertThat(permissions(null, ticket)).isEmpty();
        assertThat(permissions(customer, ticket)).containsExactlyInAnyOrder(
                CREATE_TICKET, READ_OWN_PROFILE, READ_TICKET, READ_COMMENTS, ADD_COMMENT, EDIT_DETAILS);
        assertThat(permissions(actor(Role.CUSTOMER), ticket)).containsExactlyInAnyOrder(
                CREATE_TICKET, READ_OWN_PROFILE);
        ReflectionTestUtils.setField(ticket, "status", TicketStatus.CLOSED);
        assertThat(permissions(customer, ticket)).containsExactlyInAnyOrder(
                CREATE_TICKET, READ_OWN_PROFILE, READ_TICKET, READ_COMMENTS, ADD_COMMENT);
        assertThat(permissions(actor(Role.AGENT), ticket)).isEqualTo(
                EnumSet.complementOf(EnumSet.of(DELETE_TICKET, LIST_USERS, CHANGE_ROLE)));
        assertThat(permissions(actor(Role.ADMIN), ticket)).isEqualTo(EnumSet.allOf(Action.class));
    }

    @Test
    void failsClosedForMissingTicketOrUnpersistedActor() {
        var admin = actor(Role.ADMIN);
        assertThat(permissions(admin, null)).doesNotContain(READ_TICKET, READ_COMMENTS, ADD_COMMENT, EDIT_DETAILS);
        assertThat(permissions(new User("Admin", "admin@example.org", "hash", Role.ADMIN), null)).isEmpty();
    }

    @Test
    void acceptsExactPasswordLimitsAndSaltsEachHash() {
        String minimum = "a".repeat(12);
        String first = AccountCredentials.hash(minimum.toCharArray());
        assertThat(AccountCredentials.hash(minimum.toCharArray())).isNotEqualTo(first);
        assertThat(AccountCredentials.hash("é".repeat(36).toCharArray())).isNotBlank();
    }

    @Test
    void rejectsShortBlankAndOverlongUtf8Passwords() {
        for (String invalid : new String[]{"short", " ".repeat(12), "é".repeat(37), "😀".repeat(11)}) {
            assertThatThrownBy(() -> AccountCredentials.hash(invalid.toCharArray()))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
