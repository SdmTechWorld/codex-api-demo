package com.sdmtechworld.ticketmanager.validation;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

public final class UuidFormat {
    public static final String REGEX = "(?i)[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}";
    private static final Pattern CANONICAL = Pattern.compile(REGEX);

    private UuidFormat() {}

    // UUID.fromString alone accepts abbreviated groups such as 1-2-3-4-5.
    public static Optional<UUID> parse(String value) {
        return value != null && CANONICAL.matcher(value).matches()
                ? Optional.of(UUID.fromString(value)) : Optional.empty();
    }
}
