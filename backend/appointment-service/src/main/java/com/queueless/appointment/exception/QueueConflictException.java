package com.queueless.appointment.exception;

/**
 * Raised when a single-counter queue rule prevents calling or activating another token
 * because an active (CALLED or SERVING) token already occupies the service/date counter.
 */
public class QueueConflictException extends RuntimeException {

    public QueueConflictException(String message) {
        super(message);
    }
}
