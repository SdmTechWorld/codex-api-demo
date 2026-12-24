package com.sdmtechworld.ticketmanager.ticket;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.hibernate.validator.constraints.CodePointLength;

public record UpdateTicketRequest(
        @NotBlank @CodePointLength(max = 150) @Pattern(regexp = "[^\\x00]*") String title,
        @NotBlank @CodePointLength(max = 5000) @Pattern(regexp = "[^\\x00]*") String description) {

    public UpdateTicketRequest {
        title = title == null ? null : title.strip();
        description = description == null ? null : description.strip();
    }
}
