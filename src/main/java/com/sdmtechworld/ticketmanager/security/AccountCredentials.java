package com.sdmtechworld.ticketmanager.security;

import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/** Shared account input rules for provisioning and registration. */
public final class AccountCredentials {
    private static final BCryptPasswordEncoder BCRYPT = new BCryptPasswordEncoder(12);

    private AccountCredentials() {}

    public record Identity(@NotBlank String name, @NotBlank @Email String email) {
        public Identity {
            name = name.strip();
            email = email.strip().toLowerCase(Locale.ROOT);
        }

        public void validate(Validator validator) {
            if (!validator.validate(this).isEmpty() || name.codePointCount(0, name.length()) > 100
                    || email.codePointCount(0, email.length()) > 254) {
                throw new IllegalArgumentException("Invalid name or email address");
            }
        }
    }

    public static String hash(char[] password) {
        CharBuffer input = CharBuffer.wrap(password);
        if (Character.codePointCount(password, 0, password.length) < 12
                || input.codePoints().allMatch(Character::isWhitespace)
                || StandardCharsets.UTF_8.encode(input.duplicate()).remaining() > 72) {
            throw new IllegalArgumentException("Use a nonblank password of at least 12 characters and at most 72 UTF-8 bytes");
        }
        return BCRYPT.encode(input);
    }
}
