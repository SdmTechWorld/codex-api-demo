package com.sdmtechworld.ticketmanager.auth;

import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.sdmtechworld.ticketmanager.security.AccountCredentials.InvalidField;

@RestController
@Profile("!default")
class RegistrationController {
    private final RegistrationService service;

    RegistrationController(RegistrationService service) {
        this.service = service;
    }

    record RegistrationRequest(String name, String email, String password) {
        @Override
        public String toString() {
            return "RegistrationRequest[redacted]";
        }
    }

    @PostMapping("/api/v1/auth/register")
    ResponseEntity<?> register(@RequestBody RegistrationRequest request) {
        var result = service.register(request.name(), request.email(), request.password());
        if (result.isEmpty()) {
            return ResponseEntity.of(ProblemDetail.forStatusAndDetail(
                    HttpStatus.CONFLICT, "Email already registered.")).build();
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(result.get());
    }

    @ExceptionHandler
    ProblemDetail invalidField(InvalidField failure) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Registration validation failed.");
        problem.setProperty("errors", List.of(Map.of("field", failure.field(), "message", failure.getMessage())));
        return problem;
    }

    @ExceptionHandler
    ProblemDetail invalidRequest(HttpMessageNotReadableException failure) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Expected only name, email and password.");
    }
}
