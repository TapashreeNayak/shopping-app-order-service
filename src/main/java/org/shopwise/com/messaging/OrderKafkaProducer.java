
package org.shopwise.com.messaging;

import org.shopwise.com.event.OrderCreatedEvent;
import org.shopwise.com.utils.KafkaConfigProperties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Service;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.producer.ProducerRecord;
import java.nio.charset.StandardCharsets;

@Service
public class OrderKafkaProducer {

    private static final Logger log = LoggerFactory.getLogger(OrderKafkaProducer.class);

    private static final String TOPIC =  KafkaConfigProperties.ORDER_CREATED_TOPIC;

    private final KafkaTemplate<String, OrderCreatedEvent> kafkaTemplate;

    public OrderKafkaProducer(
            KafkaTemplate<String, OrderCreatedEvent> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }


    public void publishOrderCreatedEvent( OrderCreatedEvent event, String eventId) {

        ProducerRecord<String, OrderCreatedEvent> record =
                new ProducerRecord<>(
                        TOPIC,
                        event.getOrderId().toString(),
                        event
                );

        // Propagate the original Outbox event ID.
        record.headers().add(
                "eventId",
                eventId.getBytes(StandardCharsets.UTF_8)
        );

        try {
            SendResult<String, OrderCreatedEvent> result = kafkaTemplate.send(record).get(10, TimeUnit.SECONDS );

            log.info(
                    "Order event acknowledged. Event ID: {}, Topic: {}, Partition: {}, Offset: {}",
                    eventId,
                    result.getRecordMetadata().topic(),
                    result.getRecordMetadata().partition(),
                    result.getRecordMetadata().offset()
            );

        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(
                    "Interrupted while publishing order event: " + eventId,
                    ex
            );

        } catch (ExecutionException | TimeoutException ex) {
            throw new IllegalStateException(
                    "Failed to publish order event: " + eventId,
                    ex
            );
        }
    }



    public void publishToDeadLetterTopic(
            OrderCreatedEvent event,
            String eventId,
            String aggregateId,
            int retryCount,
            String failureReason) {

        String dltTopic = "order-topic.DLT";

        ProducerRecord<String, OrderCreatedEvent> record =  new ProducerRecord<>(
                        dltTopic,
                        aggregateId,
                        event
                );

        // Original event identification
        record.headers().add(
                "eventId",
                eventId.getBytes(StandardCharsets.UTF_8)
        );

        record.headers().add(
                "aggregateId",
                aggregateId.getBytes(StandardCharsets.UTF_8)
        );

        // Original Kafka topic
        record.headers().add(
                "originalTopic",
                TOPIC.getBytes(StandardCharsets.UTF_8)
        );

        // Number of failed attempts on the original topic
        record.headers().add(
                "normalRetryCount",
                String.valueOf(retryCount)
                        .getBytes(StandardCharsets.UTF_8)
        );

        // Reason for moving the event to DLQ
        record.headers().add(
                "failureReason",
                (failureReason == null ? "Unknown failure" : failureReason)
                        .getBytes(StandardCharsets.UTF_8)
        );

        try {
            SendResult<String, OrderCreatedEvent> result =
                    kafkaTemplate.send(record).get(
                            10,
                            TimeUnit.SECONDS
                    );

            log.info(
                    "DLQ event successfully published. Event ID: {}, Topic: {}, Partition: {}, Offset: {}",
                    eventId,
                    result.getRecordMetadata().topic(),
                    result.getRecordMetadata().partition(),
                    result.getRecordMetadata().offset()
            );

        } catch (InterruptedException ex) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException(
                    "Interrupted while publishing event to DLQ: " + eventId,
                    ex
            );

        } catch (ExecutionException | TimeoutException ex) {

            throw new IllegalStateException(
                    "Failed to publish event to DLQ: " + eventId,
                    ex
            );
        }
    }

}
