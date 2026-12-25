package com.sdmtechworld.ticketmanager.comment;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.sdmtechworld.ticketmanager.user.UserResponse;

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
        var result = service.list(actor.id(), parseId(id), page, size).orElseThrow(TicketNotFound::new);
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
        return service.create(actor.id(), parseId(id), request).orElseThrow(TicketNotFound::new);
    }

    private UUID parseId(String id) {
        try {
            var uuid = UUID.fromString(id);
            if (uuid.toString().equalsIgnoreCase(id)) {
                return uuid;
            }
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInput("id", "Expected a UUID.");
        }
        throw new InvalidInput("id", "Expected a UUID.");
    }

    private static class TicketNotFound extends RuntimeException {}
    private static class InvalidInput extends RuntimeException {
        final String field;

        InvalidInput(String field, String message) {
            super(message);
            this.field = field;
        }
    }

    private record FieldError(String field, String message) {}

    @ExceptionHandler
    ProblemDetail missing(TicketNotFound error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Ticket not found.");
    }

    @ExceptionHandler
    ProblemDetail invalid(InvalidInput error) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid comment request.");
        problem.setProperty("errors", List.of(new FieldError(error.field, error.getMessage())));
        return problem;
    }

    @ExceptionHandler
    ProblemDetail invalidFields(MethodArgumentNotValidException failure) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Comment validation failed.");
        problem.setProperty("errors", failure.getFieldErrors().stream()
                .map(error -> new FieldError(error.getField(), error.getDefaultMessage()))
                .toList());
        return problem;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail malformed() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Expected only a content string.");
    }
}
