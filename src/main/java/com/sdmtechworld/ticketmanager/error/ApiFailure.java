package com.sdmtechworld.ticketmanager.error;

// Only fixed, public messages belong here. Never pass through exception text.
public final class ApiFailure extends RuntimeException {
    public enum Reason {
        INVALID_LOGIN, DUPLICATE_EMAIL, USER_NOT_FOUND, LAST_ADMIN, ASSIGNED_AGENT,
        TICKET_NOT_FOUND, ASSIGNEE_NOT_FOUND, INELIGIBLE_ASSIGNEE, INVALID_TRANSITION
    }

    private final Reason reason;

    public ApiFailure(Reason reason) {
        this.reason = reason;
    }

    Reason reason() {
        return reason;
    }
}
