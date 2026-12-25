package com.sdmtechworld.ticketmanager.ticket;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sdmtechworld.ticketmanager.security.AccessPolicy;
import com.sdmtechworld.ticketmanager.security.AccessPolicy.Action;
import com.sdmtechworld.ticketmanager.user.Role;
import com.sdmtechworld.ticketmanager.user.UserRepository;
import com.sdmtechworld.ticketmanager.user.UserResponse;

@Service
@Profile("!default")
class TicketService {
    private final TicketRepository tickets;
    private final UserRepository users;

    TicketService(TicketRepository tickets, UserRepository users) {
        this.tickets = tickets;
        this.users = users;
    }

    @Transactional
    public Optional<TicketResponse> changeStatus(UUID actorId, UUID id, TicketStatus status) {
        return updateWorkflow(actorId, id, Action.CHANGE_STATUS, ticket -> ticket.changeStatus(status));
    }

    @Transactional
    public Optional<TicketResponse> changePriority(UUID actorId, UUID id, Priority priority) {
        return updateWorkflow(actorId, id, Action.CHANGE_PRIORITY, ticket -> ticket.changePriority(priority));
    }

    private Optional<TicketResponse> updateWorkflow(UUID actorId, UUID id, Action action, Consumer<Ticket> update) {
        var actor = users.findById(actorId).orElse(null);
        if (!AccessPolicy.allows(actor, action, null)) {
            throw new AccessDeniedException("Staff access required.");
        }
        return tickets.findForUpdateById(id).map(ticket -> {
            update.accept(ticket);
            tickets.flush();
            return TicketResponse.from(ticket);
        });
    }

    static class UnknownAssignee extends RuntimeException {}
    static class IneligibleAssignee extends RuntimeException {}

    @Transactional
    public Optional<TicketResponse> assign(UUID actorId, UUID id, UUID targetId) {
        // Role changes lock the same user row before checking for assigned tickets.
        var target = targetId == null ? null : users.findByIdForUpdate(targetId).orElseThrow(UnknownAssignee::new);
        var actor = users.findById(actorId).orElse(null);
        if (!AccessPolicy.allows(actor, Action.ASSIGN, null)) {
            throw new AccessDeniedException("Staff access required.");
        }
        if (target != null && target.getRole() != Role.AGENT) {
            throw new IneligibleAssignee();
        }
        return tickets.findForUpdateById(id).map(ticket -> {
            ticket.assignTo(target);
            tickets.flush();
            return TicketResponse.from(ticket);
        });
    }

    @Transactional
    public boolean delete(UUID actorId, UUID id) {
        var actor = users.findByIdForUpdate(actorId).orElse(null);
        if (!AccessPolicy.allows(actor, Action.DELETE_TICKET, null)) {
            throw new AccessDeniedException("Only administrators can delete tickets.");
        }
        return tickets.deleteTicketById(id) == 1;
    }

    static class EditForbidden extends RuntimeException {}

    @Transactional
    public Optional<TicketResponse> update(UUID actorId, UUID id, UpdateTicketRequest request) {
        var actor = users.findById(actorId).orElseThrow(EditForbidden::new);
        return tickets.findForUpdateById(id)
                .filter(ticket -> AccessPolicy.allows(actor, Action.READ_TICKET, ticket))
                .map(ticket -> {
                    if (!AccessPolicy.allows(actor, Action.EDIT_DETAILS, ticket)) {
                        throw new EditForbidden();
                    }
                    ticket.updateDetails(request.title(), request.description());
                    tickets.flush();
                    return TicketResponse.from(ticket);
                });
    }

    @Transactional
    public TicketResponse create(UUID creatorId, CreateTicketRequest request) {
        var creator = users.getReferenceById(creatorId);
        var ticket = new Ticket(request.title(), request.description(), creator, request.priority());
        return TicketResponse.from(tickets.saveAndFlush(ticket));
    }

    @Transactional(readOnly = true)
    public Page<TicketResponse> list(UserResponse actor, String term, int page, int size) {
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")));
        if (term != null) {
            boolean staff = actor.role() == Role.AGENT || actor.role() == Role.ADMIN;
            return tickets.searchVisible(actor.id(), staff, term, pageable).map(TicketResponse::from);
        }
        var visible = switch (actor.role()) {
            case CUSTOMER -> tickets.findByCreatedById(actor.id(), pageable);
            case AGENT, ADMIN -> tickets.findAll(pageable);
        };
        return visible.map(TicketResponse::from);
    }

    @Transactional(readOnly = true)
    public Optional<TicketResponse> find(UserResponse actor, UUID id) {
        var visible = switch (actor.role()) {
            case CUSTOMER -> tickets.findByIdAndCreatedById(id, actor.id());
            case AGENT, ADMIN -> tickets.findById(id);
        };
        return visible.map(TicketResponse::from);
    }
}
