package com.sdmtechworld.ticketmanager.comment;

import java.util.Optional;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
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

    // Read the parent, page and count from one snapshot.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<Page<CommentResponse>> list(UUID actorId, UUID ticketId, int page, int size) {
        var actor = users.findById(actorId).orElse(null);
        return tickets.findById(ticketId)
                .filter(ticket -> AccessPolicy.allows(actor, AccessPolicy.Action.READ_COMMENTS, ticket))
                .map(ticket -> comments.findByTicketIdOrderByCreatedAtAscIdAsc(ticket.getId(), PageRequest.of(page, size))
                        .map(CommentResponse::from));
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
