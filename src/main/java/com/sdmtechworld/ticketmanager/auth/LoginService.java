package com.sdmtechworld.ticketmanager.auth;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import com.sdmtechworld.ticketmanager.security.AccountCredentials;
import com.sdmtechworld.ticketmanager.security.JwtConfiguration;
import com.sdmtechworld.ticketmanager.user.User;
import com.sdmtechworld.ticketmanager.user.UserRepository;

@Service
@ConditionalOnWebApplication
@Profile("!default")
class LoginService {
    private static final long LIFETIME_SECONDS = 900;
    private final UserRepository users;
    private final JwtEncoder encoder;
    // Unknown accounts still incur the same BCrypt work.
    private final String dummyHash = AccountCredentials.hash(UUID.randomUUID().toString().toCharArray());

    LoginService(UserRepository users, JwtEncoder encoder) {
        this.users = users;
        this.encoder = encoder;
    }

    record TokenResponse(String accessToken, String tokenType, long expiresIn) {
        @Override
        public String toString() {
            return "TokenResponse[redacted]";
        }
    }

    Optional<TokenResponse> login(String email, String password) {
        var user = users.findByEmail(AccountCredentials.normalizeEmail(email));
        if (!AccountCredentials.matches(password, user.map(User::getPasswordHash).orElse(dummyHash))) {
            return Optional.empty();
        }
        return user.map(this::issue);
    }

    private TokenResponse issue(User user) {
        var now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        var claims = JwtClaimsSet.builder()
                .issuer(JwtConfiguration.ISSUER)
                .audience(List.of(JwtConfiguration.AUDIENCE))
                .subject(user.getId().toString())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(LIFETIME_SECONDS))
                .build();
        var header = JwsHeader.with(JwtConfiguration.ALGORITHM).build();
        var token = encoder.encode(JwtEncoderParameters.from(header, claims));
        return new TokenResponse(token.getTokenValue(), "Bearer", LIFETIME_SECONDS);
    }
}
