package com.sdmtechworld.ticketmanager.comment;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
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
            throw new InvalidTicketId();
        }
        throw new InvalidTicketId();
    }

    private static class TicketNotFound extends RuntimeException {}
    private static class InvalidTicketId extends RuntimeException {}
    private record FieldError(String field, String message) {}

    @ExceptionHandler
    ProblemDetail missing(TicketNotFound error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Ticket not found.");
    }

    @ExceptionHandler
    ProblemDetail invalidId(InvalidTicketId error) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid ticket ID.");
        problem.setProperty("errors", List.of(new FieldError("id", "Expected a UUID.")));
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
