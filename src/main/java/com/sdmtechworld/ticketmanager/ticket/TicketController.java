package com.sdmtechworld.ticketmanager.ticket;

import java.net.URI;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.sdmtechworld.ticketmanager.user.UserResponse;

@RestController
@Profile("!default")
@RequestMapping("/api/v1/tickets")
class TicketController {
    private final TicketService service;

    TicketController(TicketService service) {
        this.service = service;
    }

    record TicketPage(List<TicketResponse> items, int page, int size, long totalElements, int totalPages) {}

    @GetMapping
    TicketPage list(@AuthenticationPrincipal UserResponse actor,
                    @RequestParam MultiValueMap<String, String> params) {
        if (!Set.of("page", "size", "q", "status", "priority", "assignedTo", "sort").containsAll(params.keySet())) {
            throw new InvalidInput("query", "Unsupported ticket query parameter.");
        }
        int page = number(params, "page", 0);
        int size = number(params, "size", 20);
        if (size < 1 || size > 100) {
            throw new InvalidInput("size", "Use a size between 1 and 100.");
        }
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new InvalidInput("page", "Page offset is too large.");
        }
        var assignedTo = single(params, "assignedTo");
        boolean unassigned = "unassigned".equals(assignedTo);
        var agentId = assignedTo == null || unassigned ? null : parseId(assignedTo, "assignedTo");
        var filters = new TicketFilters(searchTerm(params), enumFilter(params, "status", TicketStatus.class),
                enumFilter(params, "priority", Priority.class), agentId, unassigned);
        var result = service.list(actor, filters, page, size, order(single(params, "sort")));
        return new TicketPage(result.getContent(), page, size, result.getTotalElements(), result.getTotalPages());
    }

    private Sort.Order order(String value) {
        return switch (value == null ? "createdAt,desc" : value) {
            case "createdAt,desc" -> Sort.Order.desc("createdAt");
            case "createdAt,asc" -> Sort.Order.asc("createdAt");
            case "updatedAt,desc" -> Sort.Order.desc("updatedAt");
            case "updatedAt,asc" -> Sort.Order.asc("updatedAt");
            case "title,desc" -> Sort.Order.desc("title");
            case "title,asc" -> Sort.Order.asc("title");
            default -> throw new InvalidInput("sort", "Use createdAt, updatedAt or title followed by ,asc or ,desc.");
        };
    }

    private String single(MultiValueMap<String, String> params, String field) {
        var values = params.get(field);
        if (values == null) {
            return null;
        }
        if (values.size() != 1) {
            throw new InvalidInput(field, "Supply a single value.");
        }
        return values.getFirst();
    }

    private <E extends Enum<E>> E enumFilter(MultiValueMap<String, String> params, String field, Class<E> type) {
        var value = single(params, field);
        try {
            return value == null ? null : Enum.valueOf(type, value);
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInput(field, "Unknown " + field + ".");
        }
    }

    private String searchTerm(MultiValueMap<String, String> params) {
        var value = single(params, "q");
        if (value == null) {
            return null;
        }
        var term = value.strip();
        if (term.isEmpty() || term.indexOf(0) >= 0 || term.codePointCount(0, term.length()) > 100) {
            throw new InvalidInput("q", "Use 1 to 100 characters without null bytes.");
        }
        return term;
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

    @GetMapping("/{id}")
    TicketResponse detail(@AuthenticationPrincipal UserResponse actor, @PathVariable String id) {
        return service.find(actor, parseId(id)).orElseThrow(TicketNotFound::new);
    }

    record PriorityRequest(@NotBlank String priority) {}

    @PatchMapping("/{id}/priority")
    TicketResponse changePriority(@AuthenticationPrincipal UserResponse actor, @PathVariable String id,
                                  @Valid @RequestBody PriorityRequest request) {
        Priority priority;
        try {
            priority = Priority.valueOf(request.priority());
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInput("priority", "Expected LOW, MEDIUM, HIGH or CRITICAL.");
        }
        return service.changePriority(actor.id(), parseId(id), priority).orElseThrow(TicketNotFound::new);
    }

    record StatusRequest(@NotBlank String status) {}

    @PatchMapping("/{id}/status")
    TicketResponse changeStatus(@AuthenticationPrincipal UserResponse actor, @PathVariable String id,
                                @Valid @RequestBody StatusRequest request) {
        TicketStatus status;
        try {
            status = TicketStatus.valueOf(request.status());
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInput("status", "Expected OPEN, IN_PROGRESS, RESOLVED or CLOSED.");
        }
        return service.changeStatus(actor.id(), parseId(id), status).orElseThrow(TicketNotFound::new);
    }

    @ExceptionHandler
    ProblemDetail invalidTransition(Ticket.InvalidTransition error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Ticket status transition is not allowed.");
    }

    @PatchMapping("/{id}/assign")
    TicketResponse assign(@AuthenticationPrincipal UserResponse actor, @PathVariable String id,
                          @Valid @RequestBody AssignTicketRequest request) {
        var target = request.assignedTo() == null ? null : UUID.fromString(request.assignedTo());
        return service.assign(actor.id(), parseId(id), target).orElseThrow(TicketNotFound::new);
    }

    @ExceptionHandler
    ProblemDetail unknownAssignee(TicketService.UnknownAssignee error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Assignee not found.");
    }

    @ExceptionHandler
    ProblemDetail ineligible(TicketService.IneligibleAssignee error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Only agents can be assigned tickets.");
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@AuthenticationPrincipal UserResponse actor, @PathVariable String id) {
        if (!service.delete(actor.id(), parseId(id))) {
            throw new TicketNotFound();
        }
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}")
    TicketResponse update(@AuthenticationPrincipal UserResponse actor, @PathVariable String id,
                          @Valid @RequestBody UpdateTicketRequest request) {
        return service.update(actor.id(), parseId(id), request).orElseThrow(TicketNotFound::new);
    }

    @ExceptionHandler
    ProblemDetail forbidden(TicketService.EditForbidden error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "Ticket editing is not permitted.");
    }

    private UUID parseId(String id) {
        return parseId(id, "id");
    }

    private UUID parseId(String id, String field) {
        UUID ticketId;
        try {
            ticketId = UUID.fromString(id);
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInput(field, "Expected a UUID.");
        }
        if (!ticketId.toString().equalsIgnoreCase(id)) {
            throw new InvalidInput(field, "Expected a UUID.");
        }
        return ticketId;
    }

    private static class TicketNotFound extends RuntimeException {}

    @ExceptionHandler
    ProblemDetail missing(TicketNotFound error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Ticket not found.");
    }

    private static class InvalidInput extends RuntimeException {
        final String field;

        InvalidInput(String field, String message) {
            super(message);
            this.field = field;
        }
    }

    @ExceptionHandler
    ProblemDetail invalid(InvalidInput error) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid ticket request.");
        problem.setProperty("errors", List.of(new FieldError(error.field, error.getMessage())));
        return problem;
    }

    @PostMapping
    ResponseEntity<TicketResponse> create(@AuthenticationPrincipal UserResponse actor,
                                          @Valid @RequestBody CreateTicketRequest request) {
        var ticket = service.create(actor.id(), request);
        return ResponseEntity.created(URI.create("/api/v1/tickets/" + ticket.id())).body(ticket);
    }

    private record FieldError(String field, String message) {}

    @ExceptionHandler
    ProblemDetail invalidFields(MethodArgumentNotValidException failure) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Ticket validation failed.");
        problem.setProperty("errors", failure.getFieldErrors().stream()
                .map(error -> new FieldError(error.getField(), error.getDefaultMessage()))
                .toList());
        return problem;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail malformed() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Invalid ticket request body.");
    }
}
