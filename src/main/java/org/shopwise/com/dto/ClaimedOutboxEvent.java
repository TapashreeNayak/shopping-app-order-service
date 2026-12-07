package org.shopwise.com.dto;

public record ClaimedOutboxEvent(
        String eventId,
        String aggregateId,
        String payload,
        String lockToken
) {
}
