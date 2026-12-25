package com.sdmtechworld.ticketmanager.error;

/** Field validation failure with a public message that excludes the rejected value. */
public final class InvalidInput extends RuntimeException {
    private final String field;

    public InvalidInput(String field, String message) {
        super(message);
        this.field = field;
    }

    String field() {
        return field;
    }
}
