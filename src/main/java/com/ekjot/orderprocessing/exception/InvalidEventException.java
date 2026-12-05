package com.ekjot.orderprocessing.exception;

// Thrown by the Kafka listener for a message that parses but is missing required fields.
// Never reaches a REST response, so GlobalExceptionHandler does not handle it.
public class InvalidEventException extends RuntimeException {
    public InvalidEventException(String json) {
        super("Event is missing required fields: " + json);
    }
}
