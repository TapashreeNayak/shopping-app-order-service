package org.shopwise.com.event;

import java.time.LocalDateTime;

public class InventoryResponseEvent {

    private Long orderId;
    private String orderNumber;

    // RESERVED or REJECTED
    private String reservationStatus;

    // Explanation of the reservation result
    private String message;

    private LocalDateTime processedAt;

    public InventoryResponseEvent() {
    }

    public InventoryResponseEvent(
            Long orderId,
            String orderNumber,
            String reservationStatus,
            String message,
            LocalDateTime processedAt) {

        this.orderId = orderId;
        this.orderNumber = orderNumber;
        this.reservationStatus = reservationStatus;
        this.message = message;
        this.processedAt = processedAt;
    }

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public void setOrderNumber(String orderNumber) {
        this.orderNumber = orderNumber;
    }

    public String getReservationStatus() {
        return reservationStatus;
    }

    public void setReservationStatus(String reservationStatus) {
        this.reservationStatus = reservationStatus;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public LocalDateTime getProcessedAt() {
        return processedAt;
    }

    public void setProcessedAt(LocalDateTime processedAt) {
        this.processedAt = processedAt;
    }
}

