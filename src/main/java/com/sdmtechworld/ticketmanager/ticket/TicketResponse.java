package com.sdmtechworld.ticketmanager.ticket;

import java.time.Instant;
import java.util.UUID;

public record TicketResponse(UUID id, String title, String description, Priority priority,
                             TicketStatus status, UUID createdBy, UUID assignedTo,
                             Instant createdAt, Instant updatedAt) {

    public static TicketResponse from(Ticket ticket) {
        var assignee = ticket.getAssignedTo();
        return new TicketResponse(ticket.getId(), ticket.getTitle(), ticket.getDescription(),
                ticket.getPriority(), ticket.getStatus(), ticket.getCreatedBy().getId(),
                assignee == null ? null : assignee.getId(), ticket.getCreatedAt(), ticket.getUpdatedAt());
    }
}
