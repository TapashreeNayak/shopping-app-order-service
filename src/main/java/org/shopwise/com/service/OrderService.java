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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

@Service
public class OrderService {
    private final OrderRepository orderRepository;
    private final ProductClient productClient;
    private final OrderKafkaProducer kafkaProducer;

    public OrderService(
            OrderRepository orderRepository,
            ProductClient productClient,
            OrderKafkaProducer kafkaProducer) {

        this.orderRepository = orderRepository;
        this.productClient = productClient;
        this.kafkaProducer = kafkaProducer;
    }

    @Transactional
    public OrderResponse createOrder(CreateOrderRequest request) {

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
                product = productClient.getProduct(
                        itemRequest.productId());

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

        // 1. save order
        CustomerOrder savedOrder = orderRepository.save(order);


        // 2. Create Kafka event
        List<OrderItemEvent> items = order.getItems()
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
        // 3. Publish event
        kafkaProducer.publishOrderCreatedEvent(event);

        System.out.println(
                "Order sent to inventory check. Order ID: "
                        + event.getOrderId()
                        + ", Status: " + order.getStatus()
        );

        return mapToResponse(savedOrder);
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrderById(Long orderId) {

        CustomerOrder order = orderRepository.findById(orderId)
                .orElseThrow(() ->
                        new OrderNotFoundException(
                                "Order not found: " + orderId));

        return mapToResponse(order);
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> getAllOrders() {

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
