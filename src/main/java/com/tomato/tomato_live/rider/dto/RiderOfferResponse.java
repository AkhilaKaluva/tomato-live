package com.tomato.tomato_live.rider.dto;

import com.tomato.tomato_live.rider.entity.RiderOfferStatus;
import java.time.Instant;
import java.util.UUID;

public record RiderOfferResponse(
        UUID offerId,
        UUID orderId,
        RiderOfferStatus status,
        Instant expiresAt,
        Instant createdAt
) {}