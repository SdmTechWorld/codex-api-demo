package com.sdmtechworld.ticketmanager.comment;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CommentRepository extends JpaRepository<Comment, UUID> {
    Page<Comment> findByTicketIdOrderByCreatedAtAscIdAsc(UUID ticketId, Pageable pageable);
}
