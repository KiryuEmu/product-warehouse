package com.productwarehouse.migration;

/** Expected, user-actionable migration failure. The CLI prints its message without a stack trace unless --debug. */
public class MigrationException extends RuntimeException {
    public MigrationException(String message) {
        super(message);
    }

    public MigrationException(String message, Throwable cause) {
        super(message, cause);
    }
}
