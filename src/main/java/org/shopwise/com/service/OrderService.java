package org.shopwise.com.service;


import org.shopwise.com.client.ProductClient;
import org.shopwise.com.dto.CreateOrderRequest;
import org.shopwise.com.dto.OrderItemResponse;
import org.shopwise.com.dto.OrderResponse;
import org.shopwise.com.dto.ProductResponse;
import org.shopwise.com.entity.CustomerOrder;
import org.shopwise.com.entity.OrderItem;
import org.shopwise.com.entity.OrderStatus;
import org.shopwise.com.event.OrderCreatedEvent;
import org.shopwise.com.event.OrderItemEvent;
import org.shopwise.com.exception.OrderNotFoundException;
import org.shopwise.com.exception.ProductServiceException;
import org.shopwise.com.messaging.OrderKafkaProducer;
import org.shopwise.com.repository.OrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;
import org.shopwise.com.entity.OutboxEvent;
import org.shopwise.com.repository.OutboxRepository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.UUID;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

@Service
public class OrderService {
    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private final OrderRepository orderRepository;
    private final ProductClient productClient;
    private final OutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public OrderService(
            OrderRepository orderRepository,
            ProductClient productClient,
            OutboxRepository outboxRepository,
            ObjectMapper objectMapper) {

        this.orderRepository = orderRepository;
        this.productClient = productClient;
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public OrderResponse createOrder(CreateOrderRequest request) {
        log.info("createOrder method invoked");
        CustomerOrder order = new CustomerOrder();
        String orderNumber = generateOrderNumber();
        order.setCustomerId(request.customerId());
        order.setStatus(OrderStatus.PENDING_INVENTORY);
        order.setOrderNumber(orderNumber);

        BigDecimal totalAmount = BigDecimal.ZERO;

        for (CreateOrderRequest.OrderItemRequest itemRequest
                : request.items()) {

            ProductResponse product;

            try {
                product = productClient.getProduct(itemRequest.productId());

            } catch (RestClientException ex) {
                throw new ProductServiceException(
                        "Unable to communicate with Product Service",
                        ex);
            }

            if (product == null || product.price() == null) {
                throw new ProductServiceException(
                        "Invalid product response from Product Service");
            }

            BigDecimal unitPrice = product.price();

            BigDecimal subtotal = unitPrice.multiply(
                    BigDecimal.valueOf(itemRequest.quantity()));

            OrderItem orderItem = new OrderItem();

            orderItem.setProductId(product.id());
            orderItem.setProductSku(product.sku());
            orderItem.setProductName(product.name());
            orderItem.setQuantity(itemRequest.quantity());
            orderItem.setUnitPrice(unitPrice);
            orderItem.setSubtotal(subtotal);

            order.addItem(orderItem);

            totalAmount = totalAmount.add(subtotal);
        }

        order.setTotalAmount(totalAmount);


        // 1. Save Order in Oracle
        CustomerOrder savedOrder = orderRepository.save(order);
        log.info("Order saved successfully. Order ID: {}", savedOrder.getId());

        // 2. Construct OrderCreatedEvent
        List<OrderItemEvent> items = savedOrder.getItems()
                .stream()
                .map(item -> new OrderItemEvent(
                        item.getProductId(),
                        item.getQuantity()
                ))
                .toList();

        OrderCreatedEvent event = new OrderCreatedEvent(
                savedOrder.getId(),
                savedOrder.getOrderNumber(),
                savedOrder.getCustomerId(),
                savedOrder.getTotalAmount(),
                savedOrder.getStatus().name(),
                savedOrder.getCreatedAt()
        );

        event.setItems(items);

        // 3. Serialize event into JSON
        String eventPayload;

        try {
            eventPayload = objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(
                    "Unable to serialize OrderCreatedEvent", ex);
        }

        // 4. Create Outbox record
        OutboxEvent outboxEvent = new OutboxEvent(
                UUID.randomUUID().toString(),
                "ORDER",
                savedOrder.getId().toString(),
                "OrderCreatedEvent",
                eventPayload
        );

       // 5. Save Outbox record in the same transaction
        outboxRepository.save(outboxEvent);

        log.info("Order Outbox event saved. Order ID: {}, Event ID: {}",
                savedOrder.getId(),
                outboxEvent.getEventId()
        );

        return mapToResponse(savedOrder);

    }

    @Transactional(readOnly = true)
    public OrderResponse getOrderById(Long orderId) {
        log.info("createOrder method getOrderById");
        CustomerOrder order = orderRepository.findById(orderId)
                .orElseThrow(() ->
                        new OrderNotFoundException(
                                "Order not found: " + orderId));

        return mapToResponse(order);
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> getAllOrders() {
        log.info("getAllOrders method ");
        return orderRepository.findAll()
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    private OrderResponse mapToResponse(CustomerOrder order) {

        List<OrderItemResponse> items =
                order.getItems().stream()
                        .map(item -> new OrderItemResponse(
                                item.getProductId(),
                                item.getProductName(),
                                item.getQuantity(),
                                item.getUnitPrice(),
                                item.getSubtotal()))
                        .toList();

        return new OrderResponse(
                order.getId(),
                order.getCustomerId(),
                order.getStatus(),
                order.getTotalAmount(),
                order.getCreatedAt(),
                items
        );
    }

    private String generateOrderNumber() {
        return "ORD-" +
                LocalDate.now().format(
                        DateTimeFormatter.BASIC_ISO_DATE
                ) +
                "-" +
                UUID.randomUUID()
                        .toString()
                        .substring(0, 8)
                        .toUpperCase();
    }
}
