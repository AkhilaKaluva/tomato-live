package com.tomato.tomato_live.order.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record OrderResponse(
        UUID id,
        UUID customerId,
        UUID restaurantId,
        String status,
        String paymentStatus,
        BigDecimal total,
        String deliveryAddress,
        Instant createdAt
) {}