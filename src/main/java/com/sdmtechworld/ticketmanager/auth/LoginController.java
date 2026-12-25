package com.sdmtechworld.ticketmanager.auth;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.sdmtechworld.ticketmanager.error.ApiFailure;
import com.sdmtechworld.ticketmanager.error.ApiFailure.Reason;
import com.sdmtechworld.ticketmanager.error.InvalidInput;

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
    ResponseEntity<LoginService.TokenResponse> login(@RequestBody LoginRequest request) {
        if (request.email() == null || request.email().isBlank() || request.email().indexOf(0) >= 0) {
            throw new InvalidInput("email", "Required field.");
        }
        if (request.password() == null || request.password().isBlank()) {
            throw new InvalidInput("password", "Required field.");
        }
        var token = service.login(request.email(), request.password());
        if (token.isEmpty()) {
            throw new ApiFailure(Reason.INVALID_LOGIN);
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(token.get());
    }
}
