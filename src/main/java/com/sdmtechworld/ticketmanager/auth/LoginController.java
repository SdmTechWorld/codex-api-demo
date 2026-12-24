package com.sdmtechworld.ticketmanager.auth;

import java.util.List;
import java.util.Map;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnWebApplication
@Profile("!default")
class LoginController {
    private final LoginService service;

    LoginController(LoginService service) {
        this.service = service;
    }

    record LoginRequest(String email, String password) {
        @Override
        public String toString() {
            return "LoginRequest[redacted]";
        }
    }

    @PostMapping("/api/v1/auth/login")
    ResponseEntity<?> login(@RequestBody LoginRequest request) {
        if (request.email() == null || request.email().isBlank() || request.email().indexOf(0) >= 0) {
            return missingField("email");
        }
        if (request.password() == null || request.password().isBlank()) {
            return missingField("password");
        }
        var token = service.login(request.email(), request.password());
        if (token.isEmpty()) {
            return ResponseEntity.of(ProblemDetail.forStatusAndDetail(
                    HttpStatus.UNAUTHORIZED, "Invalid email or password.")).build();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(token.get());
    }

    private ResponseEntity<?> missingField(String field) {
        var problem = invalidRequest();
        problem.setProperty("errors", List.of(Map.of("field", field, "message", "Required field")));
        return ResponseEntity.of(problem).build();
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail invalidRequest() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Expected email and password.");
    }
}
