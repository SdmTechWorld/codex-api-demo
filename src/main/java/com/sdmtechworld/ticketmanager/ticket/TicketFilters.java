package com.sdmtechworld.ticketmanager.ticket;

import java.util.ArrayList;
import java.util.UUID;

import jakarta.persistence.criteria.Predicate;
import org.hibernate.query.criteria.HibernateCriteriaBuilder;
import org.springframework.data.jpa.domain.Specification;

import com.sdmtechworld.ticketmanager.user.Role;
import com.sdmtechworld.ticketmanager.user.UserResponse;

record TicketFilters(String term, TicketStatus status, Priority priority, UUID agentId, boolean unassigned) {
    Specification<Ticket> visibleTo(UserResponse actor) {
        return (ticket, query, cb) -> {
            var conditions = new ArrayList<Predicate>();
            if (actor.role() != Role.AGENT && actor.role() != Role.ADMIN) {
                conditions.add(cb.equal(ticket.get("createdBy").get("id"), actor.id()));
            }
            if (term != null) {
                // Bind the term and use the database case rules on both sides.
                var text = cb.lower(((HibernateCriteriaBuilder) cb).value(term));
                conditions.add(cb.or(
                        cb.gt(cb.locate(cb.lower(ticket.get("title")), text), 0),
                        cb.gt(cb.locate(cb.lower(ticket.get("description")), text), 0)));
            }
            if (status != null) {
                conditions.add(cb.equal(ticket.get("status"), status));
            }
            if (priority != null) {
                conditions.add(cb.equal(ticket.get("priority"), priority));
            }
            if (unassigned) {
                conditions.add(cb.isNull(ticket.get("assignedTo")));
            } else if (agentId != null) {
                conditions.add(cb.equal(ticket.get("assignedTo").get("id"), agentId));
            }
            return cb.and(conditions);
        };
    }
}
