package com.tomato.tomato_live.order.event;

import java.util.UUID;

public record OrderCreatedEvent(UUID orderId) {
}