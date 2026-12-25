package com.sdmtechworld.ticketmanager.comment;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.hibernate.validator.constraints.CodePointLength;

public record CreateCommentRequest(
        @NotBlank @CodePointLength(max = 2000) @Pattern(regexp = "[^\\x00]*") String content) {

    public CreateCommentRequest {
        content = content == null ? null : content.strip();
    }
}
