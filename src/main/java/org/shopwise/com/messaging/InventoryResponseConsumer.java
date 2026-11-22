package org.shopwise.com.messaging;

import org.shopwise.com.entity.OrderStatus;
import org.shopwise.com.event.InventoryResponseEvent;
import org.shopwise.com.entity.CustomerOrder;
import org.shopwise.com.repository.OrderRepository;
import org.shopwise.com.utils.KafkaConfigProperties;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryResponseConsumer {

    private final OrderRepository orderRepository;

    public InventoryResponseConsumer(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    @KafkaListener(
            topics = KafkaConfigProperties.INVENTORY_RESPONSE_TOPIC,
            groupId = KafkaConfigProperties.ORDER_SERVICE_GROUP
    )
    @Transactional
    public void consumeInventoryResponse(InventoryResponseEvent event) {

        CustomerOrder order = orderRepository.findById(event.getOrderId())
                .orElseThrow(() ->
                        new RuntimeException(
                                "Order not found: " + event.getOrderId()
                        )
                );

        if ("RESERVED".equals(event.getReservationStatus())) {
            order.setStatus(OrderStatus.CONFIRMED);

        } else if ("REJECTED".equals(event.getReservationStatus())) {
            order.setStatus(OrderStatus.REJECTED);
        }

        orderRepository.save(order);

        System.out.println(
                "Order status updated. Order ID: "
                        + event.getOrderId()
                        + ", Status: " + order.getStatus()
        );
    }
}
