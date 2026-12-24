package com.sdmtechworld.ticketmanager.ticket;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TicketRepository extends JpaRepository<Ticket, UUID> {
    Optional<Ticket> findByIdAndCreatedById(UUID id, UUID creatorId);

    Page<Ticket> findByCreatedById(UUID creatorId, Pageable pageable);

    boolean existsByAssignedToId(UUID userId);
}
