package com.sdmtechworld.ticketmanager.ticket;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.hibernate.validator.constraints.CodePointLength;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

public record CreateTicketRequest(
        @NotBlank @CodePointLength(max = 150) @Pattern(regexp = "[^\\x00]*") String title,
        @NotBlank @CodePointLength(max = 5000) @Pattern(regexp = "[^\\x00]*") String description,
        @JsonDeserialize(using = CreationPriority.class) Priority priority) {

    public CreateTicketRequest {
        title = title == null ? null : title.strip();
        description = description == null ? null : description.strip();
        priority = priority == null ? Priority.MEDIUM : priority;
    }

    // Only omission selects the default. Reject explicit nulls and numeric enum ordinals.
    static final class CreationPriority extends ValueDeserializer<Priority> {
        @Override
        public Priority getAbsentValue(DeserializationContext context) {
            return Priority.MEDIUM;
        }

        @Override
        public Priority getNullValue(DeserializationContext context) {
            return context.reportInputMismatch(Priority.class, "Priority cannot be null");
        }

        @Override
        public Priority deserialize(JsonParser parser, DeserializationContext context) {
            if (parser.hasToken(JsonToken.VALUE_STRING)) {
                for (Priority value : Priority.values()) {
                    if (value.name().equals(parser.getString())) {
                        return value;
                    }
                }
            }
            return context.reportInputMismatch(Priority.class, "Expected a priority name");
        }
    }
}
