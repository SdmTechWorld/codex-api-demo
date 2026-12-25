package com.sdmtechworld.ticketmanager.ticket;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Pattern;

import com.sdmtechworld.ticketmanager.validation.UuidFormat;

// The key is mandatory. Only an explicit JSON null clears an assignment.
public record AssignTicketRequest(
        @JsonProperty(required = true)
        @Pattern(regexp = UuidFormat.REGEX, message = "Expected a UUID.")
        String assignedTo) {}
