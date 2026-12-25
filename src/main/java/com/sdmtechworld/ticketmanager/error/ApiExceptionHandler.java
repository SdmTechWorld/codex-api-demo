package com.sdmtechworld.ticketmanager.error;

import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import com.sdmtechworld.ticketmanager.security.AccountCredentials.InvalidField;

import static com.sdmtechworld.ticketmanager.error.ApiProblems.problem;

@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {
    private record FieldError(String field, String message) {}

    @ExceptionHandler
    ProblemDetail failure(ApiFailure failure) {
        return switch (failure.reason()) {
            case INVALID_LOGIN -> problem(HttpStatus.UNAUTHORIZED, "Invalid email or password.");
            case DUPLICATE_EMAIL -> problem(HttpStatus.CONFLICT, "Email already registered.");
            case USER_NOT_FOUND -> problem(HttpStatus.NOT_FOUND, "User not found.");
            case LAST_ADMIN -> problem(HttpStatus.CONFLICT, "At least one administrator must remain.");
            case ASSIGNED_AGENT -> problem(HttpStatus.CONFLICT, "Reassign or unassign this agent's tickets first.");
            case TICKET_NOT_FOUND -> problem(HttpStatus.NOT_FOUND, "Ticket not found.");
            case ASSIGNEE_NOT_FOUND -> problem(HttpStatus.NOT_FOUND, "Assignee not found.");
            case INELIGIBLE_ASSIGNEE -> problem(HttpStatus.CONFLICT, "Only agents can be assigned tickets.");
            case INVALID_TRANSITION -> problem(HttpStatus.CONFLICT, "Ticket status transition is not allowed.");
        };
    }

    @ExceptionHandler
    ProblemDetail forbidden(AccessDeniedException failure) {
        return problem(HttpStatus.FORBIDDEN, "Insufficient permissions.");
    }

    @ExceptionHandler
    ProblemDetail invalid(InvalidInput failure) {
        return validation(List.of(new FieldError(failure.field(), failure.getMessage())));
    }

    @ExceptionHandler
    ProblemDetail invalidAccount(InvalidField failure) {
        return validation(List.of(new FieldError(failure.field(), failure.getMessage())));
    }

    private ProblemDetail validation(List<FieldError> errors) {
        var problem = problem(HttpStatus.BAD_REQUEST, "One or more fields are invalid.");
        problem.setProperty("errors", errors);
        return problem;
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
                                                              HttpStatusCode status, WebRequest request) {
        // Preserve MVC status and protocol headers, but discard parser and framework details.
        ProblemDetail safe;
        if (ex instanceof MethodArgumentNotValidException invalid) {
            safe = validation(invalid.getFieldErrors().stream()
                    .map(error -> new FieldError(error.getField(), error.getDefaultMessage())).toList());
        } else if (ex instanceof HttpMessageNotReadableException) {
            safe = problem(HttpStatus.BAD_REQUEST, "Invalid request body.");
        } else if (status.is5xxServerError()) {
            safe = problem(status, "An unexpected error occurred.");
        } else {
            safe = problem(status, "The request could not be processed.");
        }
        return super.handleExceptionInternal(ex, safe, headers, status, request);
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(Exception failure) {
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred.");
    }
}
