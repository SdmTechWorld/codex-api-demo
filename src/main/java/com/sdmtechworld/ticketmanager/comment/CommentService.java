package com.sdmtechworld.ticketmanager.comment;

import java.util.Optional;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sdmtechworld.ticketmanager.security.AccessPolicy;
import com.sdmtechworld.ticketmanager.ticket.TicketRepository;
import com.sdmtechworld.ticketmanager.user.UserRepository;

@Service
@Profile("!default")
class CommentService {
    private final TicketRepository tickets;
    private final UserRepository users;
    private final CommentRepository comments;

    CommentService(TicketRepository tickets, UserRepository users, CommentRepository comments) {
        this.tickets = tickets;
        this.users = users;
        this.comments = comments;
    }

    @Transactional
    public Optional<CommentResponse> create(UUID actorId, UUID ticketId, CreateCommentRequest request) {
        var author = users.findById(actorId).orElse(null);
        // Keep the parent from being deleted between the access check and insert.
        return tickets.findForUpdateById(ticketId)
                .filter(ticket -> AccessPolicy.allows(author, AccessPolicy.Action.ADD_COMMENT, ticket))
                .map(ticket -> new Comment(ticket, author, request.content()))
                .map(comments::saveAndFlush)
                .map(CommentResponse::from);
    }
}
