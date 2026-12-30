package com.project.fintech.exception;

/** Maps to HTTP 404. Also used when a resource exists but belongs to someone else, so IDs cannot be probed. */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}
