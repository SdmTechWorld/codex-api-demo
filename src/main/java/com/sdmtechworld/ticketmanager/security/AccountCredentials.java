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

    public static class InvalidField extends IllegalArgumentException {
        private final String field;

        public InvalidField(String field, String message) {
            super(message);
            this.field = field;
        }

        public String field() {
            return field;
        }
    }

    public static String normalizeEmail(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }

    public static boolean matches(String password, String hash) {
        return password != null && password.length() <= 72
                && password.getBytes(StandardCharsets.UTF_8).length <= 72
                && BCRYPT.matches(password, hash);
    }

    public record Identity(@NotBlank String name, @NotBlank @Email String email) {
        public Identity {
            name = name == null ? "" : name.strip();
            email = normalizeEmail(email);
        }

        public void validate(Validator validator) {
            if (!validator.validateProperty(this, "name").isEmpty() || name.indexOf(0) >= 0
                    || name.codePointCount(0, name.length()) > 100) {
                throw new InvalidField("name", "Use a name of 1 to 100 characters");
            }
            if (!validator.validateProperty(this, "email").isEmpty() || email.indexOf(0) >= 0
                    || email.codePoints().anyMatch(Character::isWhitespace)
                    || email.codePointCount(0, email.length()) > 254) {
                throw new InvalidField("email", "Use a valid email address of at most 254 characters");
            }
        }
    }

    public static String hash(char[] password) {
        CharBuffer input = CharBuffer.wrap(password);
        if (Character.codePointCount(password, 0, password.length) < 12
                || input.codePoints().allMatch(Character::isWhitespace)
                || StandardCharsets.UTF_8.encode(input.duplicate()).remaining() > 72) {
            throw new InvalidField("password", "Use a nonblank password of at least 12 characters and at most 72 UTF-8 bytes");
        }
        return BCRYPT.encode(input);
    }
}
