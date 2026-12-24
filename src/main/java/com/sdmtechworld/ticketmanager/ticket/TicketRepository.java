package com.sdmtechworld.ticketmanager.ticket;

import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface TicketRepository extends JpaRepository<Ticket, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Ticket> findForUpdateById(UUID id);

    Optional<Ticket> findByIdAndCreatedById(UUID id, UUID creatorId);

    Page<Ticket> findByCreatedById(UUID creatorId, Pageable pageable);

    boolean existsByAssignedToId(UUID userId);
}
