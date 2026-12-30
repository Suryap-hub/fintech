package com.project.fintech.dto.transaction;

/**
 * A request that can be protected by an Idempotency-Key. The fingerprint is a canonical text form
 * of the request: the same key sent with a different fingerprint is rejected.
 */
public interface IdempotentRequest {

    String fingerprint();
}
