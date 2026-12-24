package com.sdmtechworld.ticketmanager.auth;

import java.util.Optional;

import jakarta.validation.Validator;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sdmtechworld.ticketmanager.security.AccountCredentials;
import com.sdmtechworld.ticketmanager.security.AccountCredentials.Identity;
import com.sdmtechworld.ticketmanager.user.UserRepository;
import com.sdmtechworld.ticketmanager.user.UserResponse;

@Service
@Profile("!default")
class RegistrationService {
    private final UserRepository users;
    private final Validator validator;

    RegistrationService(UserRepository users, Validator validator) {
        this.users = users;
        this.validator = validator;
    }

    @Transactional
    public Optional<UserResponse> register(String name, String email, String password) {
        var identity = new Identity(name, email);
        identity.validate(validator);
        String hash = AccountCredentials.hash(password == null ? new char[0] : password.toCharArray());
        if (users.insertCustomer(identity.name(), identity.email(), hash) == 0) {
            return Optional.empty();
        }
        return Optional.of(UserResponse.from(users.findByEmail(identity.email()).orElseThrow()));
    }
}
