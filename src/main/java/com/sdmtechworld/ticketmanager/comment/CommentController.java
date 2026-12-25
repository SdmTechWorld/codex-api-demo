package com.sdmtechworld.ticketmanager.comment;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.sdmtechworld.ticketmanager.error.ApiFailure;
import com.sdmtechworld.ticketmanager.error.ApiFailure.Reason;
import com.sdmtechworld.ticketmanager.error.InvalidInput;
import com.sdmtechworld.ticketmanager.user.UserResponse;
import com.sdmtechworld.ticketmanager.validation.UuidFormat;

@RestController
@Profile("!default")
@RequestMapping("/api/v1/tickets/{id}/comments")
class CommentController {
    private final CommentService service;

    CommentController(CommentService service) {
        this.service = service;
    }

    record CommentPage(List<CommentResponse> items, int page, int size, long totalElements, int totalPages) {}

    @GetMapping
    CommentPage list(@AuthenticationPrincipal UserResponse actor, @PathVariable String id,
                     @RequestParam MultiValueMap<String, String> params) {
        if (!Set.of("page", "size").containsAll(params.keySet())) {
            throw new InvalidInput("query", "Only page and size are supported.");
        }
        int page = number(params, "page", 0);
        int size = number(params, "size", 20);
        if (size < 1 || size > 100) {
            throw new InvalidInput("size", "Use a size between 1 and 100.");
        }
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new InvalidInput("page", "Page offset is too large.");
        }
        var result = service.list(actor.id(), parseId(id), page, size).orElseThrow(() -> new ApiFailure(Reason.TICKET_NOT_FOUND));
        return new CommentPage(result.getContent(), page, size, result.getTotalElements(), result.getTotalPages());
    }

    private int number(MultiValueMap<String, String> params, String field, int defaultValue) {
        var values = params.get(field);
        if (values == null) {
            return defaultValue;
        }
        if (values.size() != 1 || !values.getFirst().matches("[0-9]+")) {
            throw new InvalidInput(field, "Supply a single nonnegative integer.");
        }
        try {
            return Integer.parseInt(values.getFirst());
        } catch (NumberFormatException invalid) {
            throw new InvalidInput(field, "Number is too large.");
        }
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    CommentResponse create(@AuthenticationPrincipal UserResponse actor, @PathVariable String id,
                           @Valid @RequestBody CreateCommentRequest request) {
        return service.create(actor.id(), parseId(id), request).orElseThrow(() -> new ApiFailure(Reason.TICKET_NOT_FOUND));
    }

    private UUID parseId(String id) {
        return UuidFormat.parse(id).orElseThrow(() -> new InvalidInput("id", "Expected a UUID."));
    }
}
