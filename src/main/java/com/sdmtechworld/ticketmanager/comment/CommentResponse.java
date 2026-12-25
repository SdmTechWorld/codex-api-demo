package com.sdmtechworld.ticketmanager.comment;

import java.time.Instant;
import java.util.UUID;

public record CommentResponse(UUID id, UUID ticketId, UUID authorId, String content, Instant createdAt) {
    static CommentResponse from(Comment comment) {
        return new CommentResponse(comment.getId(), comment.getTicket().getId(), comment.getAuthor().getId(),
                comment.getContent(), comment.getCreatedAt());
    }
}
