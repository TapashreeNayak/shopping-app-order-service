package org.shopwise.com.dto;

public record DltClaimedEvent(
        String eventId,
        String aggregateId,
        String payload,
        int retryCount,
        String failureReason,
        String lockToken
) {
}
