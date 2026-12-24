package com.sdmtechworld.ticketmanager.security;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtConfigurationTest {
    private final JwtConfiguration config = new JwtConfiguration();

    private String key() {
        return Base64.getEncoder().encodeToString(new SecureRandom().generateSeed(32));
    }

    @Test
    void rejectsUnusableKeys() {
        for (var value : List.of("", "bad!", "YWJj")) {
            assertThatThrownBy(() -> config.signingKey(value)).isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void requiresValidSignatureIssuerAudienceSubjectAndExpiry() {
        var secret = config.signingKey(key());
        var encoder = config.jwtEncoder(secret);
        var decoder = config.jwtDecoder(secret);
        var header = JwsHeader.with(JwtConfiguration.ALGORITHM).build();
        var expected = JwtClaimsSet.builder().subject(UUID.randomUUID().toString())
                .issuer(JwtConfiguration.ISSUER).audience(List.of(JwtConfiguration.AUDIENCE))
                .issuedAt(Instant.now().minusSeconds(15)).build();
        var valid = JwtClaimsSet.from(expected).expiresAt(Instant.now().plusSeconds(60)).build();
        var token = encoder.encode(JwtEncoderParameters.from(header, valid)).getTokenValue();
        decoder.decode(token);
        var otherDecoder = config.jwtDecoder(config.signingKey(key()));
        assertThatThrownBy(() -> otherDecoder.decode(token)).isInstanceOf(JwtException.class);
        for (var claims : List.of(expected,
                JwtClaimsSet.from(valid).expiresAt(Instant.now().minusSeconds(1)).build(),
                JwtClaimsSet.from(valid).expiresAt(Instant.now().plusSeconds(901)).build(),
                JwtClaimsSet.from(valid).issuedAt(Instant.now().plusSeconds(30)).build(),
                JwtClaimsSet.from(valid).issuer("urn:other").build(),
                JwtClaimsSet.from(valid).audience(List.of("other")).build(),
                JwtClaimsSet.from(valid).subject("invalid").build())) {
            var invalid = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
            assertThatThrownBy(() -> decoder.decode(invalid)).isInstanceOf(JwtException.class);
        }
    }
}
