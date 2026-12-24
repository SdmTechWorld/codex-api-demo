package com.sdmtechworld.ticketmanager.user;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
@Profile("!default")
class UserManagementController {
    private final UserManagementService service;

    UserManagementController(UserManagementService service) {
        this.service = service;
    }

    record UserPage(List<UserResponse> items, int page, int size, long totalElements, int totalPages) {}
    record RoleRequest(String role) {}

    @GetMapping
    UserPage list(@RequestParam MultiValueMap<String, String> params) {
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
        var result = service.list(page, size);
        return new UserPage(result.getContent(), page, size, result.getTotalElements(), result.getTotalPages());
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

    @PatchMapping("/{id}/role")
    UserResponse changeRole(@AuthenticationPrincipal UserResponse actor,
                            @PathVariable String id, @RequestBody RoleRequest request) {
        UUID target;
        try {
            target = UUID.fromString(id);
            if (!target.toString().equalsIgnoreCase(id)) {
                throw new InvalidInput("id", "Expected a UUID.");
            }
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInput("id", "Expected a UUID.");
        }
        Role role;
        try {
            role = Role.valueOf(request.role() == null ? "" : request.role());
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInput("role", "Expected CUSTOMER, AGENT or ADMIN.");
        }
        return service.changeRole(actor.id(), target, role);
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
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid user request.");
        problem.setProperty("errors", List.of(Map.of("field", error.field, "message", error.getMessage())));
        return problem;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail malformed() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Expected only a role field.");
    }

    @ExceptionHandler(UserManagementService.UserNotFound.class)
    ProblemDetail missing() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "User not found.");
    }

    @ExceptionHandler
    ProblemDetail conflict(UserManagementService.RoleConflict error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, error.getMessage());
    }
}
