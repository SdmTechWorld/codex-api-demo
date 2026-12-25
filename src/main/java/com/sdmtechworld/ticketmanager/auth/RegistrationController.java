package com.sdmtechworld.ticketmanager.auth;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.sdmtechworld.ticketmanager.error.ApiFailure;
import com.sdmtechworld.ticketmanager.error.ApiFailure.Reason;
import com.sdmtechworld.ticketmanager.user.UserResponse;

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
    ResponseEntity<UserResponse> register(@RequestBody RegistrationRequest request) {
        var result = service.register(request.name(), request.email(), request.password());
        if (result.isEmpty()) {
            throw new ApiFailure(Reason.DUPLICATE_EMAIL);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(result.get());
    }
}
