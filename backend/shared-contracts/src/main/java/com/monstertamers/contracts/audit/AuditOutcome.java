package com.monstertamers.contracts.audit;

/** Standardized outcome values for security audit log entries. */
public enum AuditOutcome {
    SUCCESS("success"),
    DENIED("denied"),
    FAILURE("failure");

    private final String value;

    AuditOutcome(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }
}