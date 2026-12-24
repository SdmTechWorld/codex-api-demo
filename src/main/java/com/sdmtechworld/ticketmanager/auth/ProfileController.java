package com.sdmtechworld.ticketmanager.auth;

import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.sdmtechworld.ticketmanager.user.UserResponse;

@RestController
@Profile("!default")
class ProfileController {
    @GetMapping("/api/v1/auth/me")
    UserResponse currentUser(@AuthenticationPrincipal UserResponse user) {
        return user;
    }
}
