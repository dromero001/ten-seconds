package io.github.dromero001.tenseconds.iso20022;

/** What arrived is not a message we can act on. */
public final class InvalidMessageException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    InvalidMessageException(String message, Throwable cause) {
        super(message, cause);
    }

    InvalidMessageException(String message) {
        super(message);
    }
}
