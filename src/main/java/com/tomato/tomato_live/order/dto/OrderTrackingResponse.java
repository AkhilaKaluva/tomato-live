package com.tomato.tomato_live.order.dto;

import java.time.Instant;
import java.util.UUID;

public record OrderTrackingResponse(
        UUID orderId,
        String status,
        UUID riderId,
        Double riderLatitude,
        Double riderLongitude,
        Instant updatedAt
) {}