package com.sdmtechworld.ticketmanager.ticket;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TicketRepository extends JpaRepository<Ticket, UUID> {
    Page<Ticket> findByCreatedById(UUID creatorId, Pageable pageable);

    boolean existsByAssignedToId(UUID userId);
}
