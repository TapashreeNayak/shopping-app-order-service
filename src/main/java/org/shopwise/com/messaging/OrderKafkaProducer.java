package org.shopwise.com.messaging;

import org.shopwise.com.event.OrderCreatedEvent;
import org.shopwise.com.utils.KafkaConfigProperties;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Service;
import java.util.concurrent.CompletableFuture;

@Service
public class OrderKafkaProducer {

    private static final String TOPIC = KafkaConfigProperties.ORDER_CREATED_TOPIC;

    private final KafkaTemplate<String, OrderCreatedEvent> kafkaTemplate;

    public OrderKafkaProducer(
            KafkaTemplate<String, OrderCreatedEvent> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void publishOrderCreatedEvent(OrderCreatedEvent event) {

        CompletableFuture<SendResult<String, OrderCreatedEvent>> future =
                kafkaTemplate.send(TOPIC,
                        event.getOrderId().toString(), event);

        future.whenComplete((result, exception) -> {

            if (exception == null) {
                System.out.println(
                        "Order event published successfully. Order ID: "
                                + event.getOrderId()
                                + ", Partition: "
                                + result.getRecordMetadata().partition()
                                + ", Offset: "
                                + result.getRecordMetadata().offset()
                );
            } else {
                System.err.println(
                        "Failed to publish order event: "
                                + exception.getMessage()
                );
            }
        });
    }
}
