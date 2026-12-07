package org.shopwise.com.service;


import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


@Service
public class OutboxCompletionService {

    private static final Logger log = LoggerFactory.getLogger(OutboxCompletionService.class);
    private final JdbcTemplate jdbcTemplate;

    @Value("${outbox.publisher.max-attempts:5}")
    private int maxAttempts;

    public OutboxCompletionService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public void markPublished(String eventId, String lockToken) {

        int updated = jdbcTemplate.update(
                """
                UPDATE ORDER_OUTBOX_EVENTS
                SET STATUS = 'PUBLISHED',
                    PUBLISHED_AT = SYSTIMESTAMP,
                    LOCKED_UNTIL = NULL,
                    LAST_ERROR = NULL
                WHERE EVENT_ID = ?
                  AND STATUS = 'PROCESSING'
                  AND LOCK_TOKEN = ?
                """,
                eventId,
                lockToken
        );

        if (updated != 1) {
            throw new IllegalStateException(
                    "Unable to mark event as PUBLISHED: " + eventId
            );
        }
    }


    @Transactional
    public void scheduleRetry(
            String eventId,
            String lockToken,
            String errorMessage) {

        Integer currentRetryCount = jdbcTemplate.queryForObject(
                """
                SELECT RETRY_COUNT
                FROM ORDER_OUTBOX_EVENTS
                WHERE EVENT_ID = ?
                  AND STATUS = 'PROCESSING'
                  AND LOCK_TOKEN = ?
                """,
                Integer.class,
                eventId,
                lockToken
        );

        if (currentRetryCount == null) {
            throw new IllegalStateException(
                    "Outbox event is no longer owned by this publisher: " + eventId
            );
        }

        int newRetryCount = currentRetryCount + 1;

        String safeError = errorMessage == null
                ? "Unknown publishing error"
                : errorMessage.substring(0, Math.min(errorMessage.length(), 2000));

        // Maximum attempts reached: move the event to FAILED.
        if (newRetryCount >= maxAttempts) {

            int updated = jdbcTemplate.update(
                    """
                    UPDATE ORDER_OUTBOX_EVENTS
                    SET STATUS = 'FAILED',
                        RETRY_COUNT = ?,
                        NEXT_ATTEMPT_AT = NULL,
                        LOCKED_UNTIL = NULL,
                        LOCK_TOKEN = NULL,
                        LAST_ERROR = ?
                    WHERE EVENT_ID = ?
                      AND STATUS = 'PROCESSING'
                      AND LOCK_TOKEN = ?
                    """,
                    newRetryCount,
                    safeError,
                    eventId,
                    lockToken
            );

            if (updated != 1) {
                throw new IllegalStateException(
                        "Could not move event to FAILED: " + eventId
                );
            }

            log.error(
                    "Outbox event moved to FAILED after {} attempts. Event ID: {}",
                    newRetryCount,
                    eventId
            );

            return;
        }

        // Otherwise, calculate exponential backoff.
        int delaySeconds = Math.min(
                300,
                5 * (1 << Math.min(newRetryCount - 1, 6))
        );

        int updated = jdbcTemplate.update(
                """
                UPDATE ORDER_OUTBOX_EVENTS
                SET STATUS = 'PENDING',
                    RETRY_COUNT = ?,
                    NEXT_ATTEMPT_AT =
                        SYSTIMESTAMP + NUMTODSINTERVAL(?, 'SECOND'),
                    LOCKED_UNTIL = NULL,
                    LOCK_TOKEN = NULL,
                    LAST_ERROR = ?
                WHERE EVENT_ID = ?
                  AND STATUS = 'PROCESSING'
                  AND LOCK_TOKEN = ?
                """,
                newRetryCount,
                delaySeconds,
                safeError,
                eventId,
                lockToken
        );

        if (updated != 1) {
            throw new IllegalStateException(
                    "Could not schedule retry for event: " + eventId
            );
        }

        log.warn(
                "Outbox retry scheduled. Event ID: {}, attempt: {}, delay: {} seconds",
                eventId,
                newRetryCount,
                delaySeconds
        );
    }


    @Transactional
    public void markDeadLettered(String eventId, String lockToken) {

        int updated = jdbcTemplate.update(
                """
                UPDATE ORDER_OUTBOX_EVENTS
                SET STATUS = 'DEAD_LETTERED',
                    DLT_PUBLISHED_AT = SYSTIMESTAMP,
                    DLT_LAST_ERROR = NULL,
                    LOCKED_UNTIL = NULL,
                    LOCK_TOKEN = NULL
                WHERE EVENT_ID = ?
                  AND STATUS = 'DLT_PROCESSING'
                  AND LOCK_TOKEN = ?
                """,
                eventId,
                lockToken
        );

        if (updated != 1) {
            throw new IllegalStateException(
                    "Could not complete DLQ delivery for event: " + eventId
            );
        }
    }

    @Transactional
    public void scheduleDltRetry(
            String eventId,
            String lockToken,
            String errorMessage) {

        Integer currentRetryCount = jdbcTemplate.queryForObject(
                """
                SELECT DLT_RETRY_COUNT
                FROM ORDER_OUTBOX_EVENTS
                WHERE EVENT_ID = ?
                  AND STATUS = 'DLT_PROCESSING'
                  AND LOCK_TOKEN = ?
                """,
                Integer.class,
                eventId,
                lockToken
        );

        if (currentRetryCount == null) {
            throw new IllegalStateException(
                    "DLQ event is no longer owned by this publisher: " + eventId
            );
        }

        int newRetryCount = currentRetryCount + 1;

        String safeError = errorMessage == null
                ? "Unknown DLQ publishing error"
                : errorMessage.substring(0, Math.min(errorMessage.length(), 2000));

        int delaySeconds = Math.min(
                300,
                5 * (1 << Math.min(newRetryCount - 1, 6))
        );

        int updated = jdbcTemplate.update(
                """
                UPDATE ORDER_OUTBOX_EVENTS
                SET STATUS = 'FAILED',
                    DLT_RETRY_COUNT = ?,
                    DLT_NEXT_ATTEMPT_AT =
                        SYSTIMESTAMP + NUMTODSINTERVAL(?, 'SECOND'),
                    DLT_LAST_ERROR = ?,
                    LOCKED_UNTIL = NULL,
                    LOCK_TOKEN = NULL
                WHERE EVENT_ID = ?
                  AND STATUS = 'DLT_PROCESSING'
                  AND LOCK_TOKEN = ?
                """,
                newRetryCount,
                delaySeconds,
                safeError,
                eventId,
                lockToken
        );

        if (updated != 1) {
            throw new IllegalStateException(
                    "Could not schedule DLQ retry for event: " + eventId
            );
        }
    }

}

