package com.sdmtechworld.ticketmanager.ticket;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Pattern;

// The key is mandatory. Only an explicit JSON null clears an assignment.
public record AssignTicketRequest(
        @JsonProperty(required = true)
        @Pattern(regexp = "(?i)[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}", message = "Expected a UUID.")
        String assignedTo) {}
