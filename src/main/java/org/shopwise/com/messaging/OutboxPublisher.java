package org.shopwise.com.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.shopwise.com.dto.ClaimedOutboxEvent;
import org.shopwise.com.event.OrderCreatedEvent;

import org.shopwise.com.service.OutboxClaimService;
import org.shopwise.com.service.OutboxCompletionService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class OutboxPublisher {

    private static final Logger log =
            LoggerFactory.getLogger(OutboxPublisher.class);

    private static final int MAX_EVENTS_PER_RUN = 10;

    private final OutboxClaimService claimService;
    private final OutboxCompletionService completionService;
    private final OrderKafkaProducer kafkaProducer;
    private final ObjectMapper objectMapper;

    public OutboxPublisher(
            OutboxClaimService claimService,
            OutboxCompletionService completionService,
            OrderKafkaProducer kafkaProducer,
            ObjectMapper objectMapper) {

        this.claimService = claimService;
        this.completionService = completionService;
        this.kafkaProducer = kafkaProducer;
        this.objectMapper = objectMapper;
    }

    @Scheduled(fixedDelayString = "${outbox.publisher.fixed-delay-ms:1000}")
    public void publishPendingEvents() {

        for (int i = 0; i < MAX_EVENTS_PER_RUN; i++) {

            Optional<ClaimedOutboxEvent> optionalEvent;

            try {
                optionalEvent = claimService.claimNextEvent();
            } catch (Exception ex) {
                log.error("Unable to claim Outbox event", ex);
                return;
            }

            if (optionalEvent.isEmpty()) {
                return;
            }

            ClaimedOutboxEvent outboxEvent = optionalEvent.get();

            try {
                // 1. Convert stored JSON back into the event object.
                OrderCreatedEvent event =
                        objectMapper.readValue(
                                outboxEvent.payload(),
                                OrderCreatedEvent.class
                        );

                // 2. Publish and wait for Kafka acknowledgement.
                kafkaProducer.publishOrderCreatedEvent(event,  outboxEvent.eventId() );

                // 3. Mark as published only after acknowledgement.
                completionService.markPublished(
                        outboxEvent.eventId(), outboxEvent.lockToken()
                );

                log.info(
                        "Outbox event successfully published. " +
                                "Event ID: {}, Order ID: {}",
                        outboxEvent.eventId(),
                        outboxEvent.aggregateId()
                );

            } catch (Exception ex) {

                log.error(
                        "Outbox event publication failed. Event ID: {}",
                        outboxEvent.eventId(),
                        ex
                );

                try {
                    completionService.scheduleRetry(
                            outboxEvent.eventId(),
                            outboxEvent.lockToken(),
                            ex.getMessage()
                    );

                } catch (Exception retryException) {

                    log.error(
                            "Unable to schedule retry. Event ID: {}. " +
                                    "The processing lease will allow recovery.",
                            outboxEvent.eventId(),
                            retryException
                    );
                }
            }
        }
    }
}

