package com.sdmtechworld.ticketmanager.ticket;

import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface TicketRepository extends JpaRepository<Ticket, UUID> {
    @Modifying
    @Query("delete from Ticket t where t.id = :id")
    int deleteTicketById(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Ticket> findForUpdateById(UUID id);

    Optional<Ticket> findByIdAndCreatedById(UUID id, UUID creatorId);

    Page<Ticket> findByCreatedById(UUID creatorId, Pageable pageable);

    @Query("""
            select t from Ticket t
            where (:staff = true or t.createdBy.id = :actorId)
              and (locate(lower(:term), lower(t.title)) > 0
                or locate(lower(:term), lower(t.description)) > 0)
            """)
    Page<Ticket> searchVisible(UUID actorId, boolean staff, String term, Pageable pageable);

    boolean existsByAssignedToId(UUID userId);
}
