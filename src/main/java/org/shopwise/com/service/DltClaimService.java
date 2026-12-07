package org.shopwise.com.service;


import org.shopwise.com.dto.DltClaimedEvent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
public class DltClaimService {

    private final JdbcTemplate jdbcTemplate;

    public DltClaimService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public Optional<DltClaimedEvent> claimNextFailedEvent() {

        String sql = """
                SELECT EVENT_ID,
                       AGGREGATE_ID,
                       PAYLOAD,
                       DLT_RETRY_COUNT,
                       LAST_ERROR
                FROM ORDER_OUTBOX_EVENTS
                WHERE
                    (
                        STATUS = 'FAILED'
                        AND (
                            DLT_NEXT_ATTEMPT_AT IS NULL
                            OR DLT_NEXT_ATTEMPT_AT <= SYSTIMESTAMP
                        )
                    )
                    OR
                    (
                        STATUS = 'DLT_PROCESSING'
                        AND LOCKED_UNTIL <= SYSTIMESTAMP
                    )
                ORDER BY CREATED_AT
                FOR UPDATE SKIP LOCKED
                """;

        Optional<DltClaimedEvent> claimed = jdbcTemplate.query(
                connection -> {
                    var ps = connection.prepareStatement(sql);
                    ps.setMaxRows(1);
                    return ps;
                },
                rs -> {
                    if (!rs.next()) {
                        return Optional.empty();
                    }

                    return Optional.of(new DltClaimedEvent(
                            rs.getString("EVENT_ID"),
                            rs.getString("AGGREGATE_ID"),
                            rs.getString("PAYLOAD"),
                            rs.getInt("DLT_RETRY_COUNT"),
                            rs.getString("LAST_ERROR"),
                            UUID.randomUUID().toString()
                    ));
                }
        );

        if (claimed.isEmpty()) {
            return Optional.empty();
        }

        DltClaimedEvent event = claimed.get();

        int updated = jdbcTemplate.update(
                """
                UPDATE ORDER_OUTBOX_EVENTS
                SET STATUS = 'DLT_PROCESSING',
                    LOCKED_UNTIL = SYSTIMESTAMP + INTERVAL '120' SECOND,
                    LOCK_TOKEN = ?
                WHERE EVENT_ID = ?
                """,
                event.lockToken(),
                event.eventId()
        );

        if (updated != 1) {
            throw new IllegalStateException(
                    "Could not claim event for DLQ delivery: " + event.eventId()
            );
        }

        return Optional.of(event);
    }
}
