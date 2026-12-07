package org.shopwise.com.service;

import org.shopwise.com.dto.ClaimedOutboxEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;
import java.util.Optional;
import java.util.UUID;

@Service
public class OutboxClaimService {
    private static final Logger log = LoggerFactory.getLogger(OutboxClaimService.class);

    private final JdbcTemplate jdbcTemplate;

    public OutboxClaimService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public Optional<ClaimedOutboxEvent> claimNextEvent() {

        String sql = """
            SELECT EVENT_ID, AGGREGATE_ID, PAYLOAD
            FROM ORDER_OUTBOX_EVENTS
            WHERE
                (
                    STATUS = 'PENDING'
                    AND (
                        NEXT_ATTEMPT_AT IS NULL
                        OR NEXT_ATTEMPT_AT <= SYSTIMESTAMP
                    )
                )
                OR
                (
                    STATUS = 'PROCESSING'
                    AND LOCKED_UNTIL <= SYSTIMESTAMP
                )
            ORDER BY CREATED_AT
            FOR UPDATE SKIP LOCKED
            """;

        String lockToken = UUID.randomUUID().toString();

        Optional<ClaimedOutboxEvent> candidate =
                jdbcTemplate.query(
                        (PreparedStatementCreator) connection -> {
                            PreparedStatement ps =
                                    connection.prepareStatement(sql);
                            ps.setMaxRows(1);
                            return ps;
                        },
                        rs -> {
                            if (!rs.next()) {
                                return Optional.empty();
                            }

                            return Optional.of(
                                    new ClaimedOutboxEvent(
                                            rs.getString("EVENT_ID"),
                                            rs.getString("AGGREGATE_ID"),
                                            rs.getString("PAYLOAD"),
                                            lockToken
                                    )
                            );
                        }
                );

        if (candidate.isEmpty()) {
            return Optional.empty();
        }

        ClaimedOutboxEvent event = candidate.get();

        int updated = jdbcTemplate.update(
                """
                UPDATE ORDER_OUTBOX_EVENTS
                SET STATUS = 'PROCESSING',
                    LOCKED_UNTIL =
                        SYSTIMESTAMP + INTERVAL '60' SECOND,
                    LOCK_TOKEN = ?
                WHERE EVENT_ID = ?
                """,
                event.lockToken(),
                event.eventId()
        );

        if (updated != 1) {
            throw new IllegalStateException(
                    "Unable to claim Outbox event: " + event.eventId()
            );
        }

        return candidate;
    }
}

