package org.shopwise.com.messaging;


import com.fasterxml.jackson.databind.ObjectMapper;
import org.shopwise.com.dto.DltClaimedEvent;
import org.shopwise.com.event.OrderCreatedEvent;
import org.shopwise.com.service.DltClaimService;
import org.shopwise.com.service.OutboxCompletionService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class DltPublisher {

    private static final Logger log =
            LoggerFactory.getLogger(DltPublisher.class);

    private static final int MAX_EVENTS_PER_RUN = 10;

    private final DltClaimService dltClaimService;
    private final OutboxCompletionService completionService;
    private final OrderKafkaProducer kafkaProducer;
    private final ObjectMapper objectMapper;

    public DltPublisher(
            DltClaimService dltClaimService,
            OutboxCompletionService completionService,
            OrderKafkaProducer kafkaProducer,
            ObjectMapper objectMapper) {

        this.dltClaimService = dltClaimService;
        this.completionService = completionService;
        this.kafkaProducer = kafkaProducer;
        this.objectMapper = objectMapper;
    }

    @Scheduled(
            fixedDelayString = "${outbox.dlt.fixed-delay-ms:2000}"
    )
    public void publishFailedEvents() {

        for (int i = 0; i < MAX_EVENTS_PER_RUN; i++) {

            Optional<DltClaimedEvent> optionalEvent;

            try {
                optionalEvent =
                        dltClaimService.claimNextFailedEvent();
            } catch (Exception ex) {
                log.error("Failed to claim event for DLQ publishing", ex);
                return;
            }

            if (optionalEvent.isEmpty()) {
                return;
            }

            DltClaimedEvent claimedEvent = optionalEvent.get();

            try {
                OrderCreatedEvent event = objectMapper.readValue(
                        claimedEvent.payload(),
                        OrderCreatedEvent.class
                );

                kafkaProducer.publishToDeadLetterTopic(
                        event,
                        claimedEvent.eventId(),
                        claimedEvent.aggregateId(),
                        claimedEvent.retryCount(),
                        claimedEvent.failureReason()
                );

                completionService.markDeadLettered(
                        claimedEvent.eventId(),
                        claimedEvent.lockToken()
                );

            } catch (Exception ex) {

                log.error(
                        "DLQ publishing failed for event {}",
                        claimedEvent.eventId(),
                        ex
                );

                try {
                    completionService.scheduleDltRetry(
                            claimedEvent.eventId(),
                            claimedEvent.lockToken(),
                            ex.getMessage()
                    );
                } catch (Exception completionException) {
                    log.error(
                            "Could not schedule DLQ retry for event {}. "
                                    + "The lease will allow recovery.",
                            claimedEvent.eventId(),
                            completionException
                    );
                }
            }
        }
    }
}

