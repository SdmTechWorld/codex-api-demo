package com.sdmtechworld.ticketmanager.security;

import com.sdmtechworld.ticketmanager.ticket.Ticket;
import com.sdmtechworld.ticketmanager.ticket.TicketStatus;
import com.sdmtechworld.ticketmanager.user.Role;
import com.sdmtechworld.ticketmanager.user.User;

/** Supply the authenticated user with its current database role. */
public final class AccessPolicy {
    public enum Action {
        CREATE_TICKET, READ_OWN_PROFILE, READ_TICKET, READ_COMMENTS, ADD_COMMENT,
        EDIT_DETAILS, ASSIGN, CHANGE_STATUS, CHANGE_PRIORITY, VIEW_DASHBOARD,
        DELETE_TICKET, LIST_USERS, CHANGE_ROLE
    }

    private AccessPolicy() {}

    public static boolean allows(User actor, Action action, Ticket ticket) {
        if (actor == null || actor.getId() == null || actor.getRole() == null) {
            return false;
        }
        boolean admin = actor.getRole() == Role.ADMIN;
        boolean staff = admin || actor.getRole() == Role.AGENT;
        return switch (action) {
            case CREATE_TICKET, READ_OWN_PROFILE -> true;
            case READ_TICKET, READ_COMMENTS, ADD_COMMENT -> ticket != null && (staff || owns(actor, ticket));
            case EDIT_DETAILS -> ticket != null && (staff || (owns(actor, ticket)
                    && ticket.getStatus() == TicketStatus.OPEN));
            case ASSIGN, CHANGE_STATUS, CHANGE_PRIORITY, VIEW_DASHBOARD -> staff;
            case DELETE_TICKET, LIST_USERS, CHANGE_ROLE -> admin;
        };
    }

    private static boolean owns(User actor, Ticket ticket) {
        return actor.getId().equals(ticket.getCreatedBy().getId());
    }
}
