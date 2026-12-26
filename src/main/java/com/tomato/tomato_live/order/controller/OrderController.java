
package com.tomato.tomato_live.order.controller;

import com.tomato.tomato_live.order.dto.CreateOrderRequest;
import com.tomato.tomato_live.order.dto.OrderResponse;
import com.tomato.tomato_live.order.dto.UpdateOrderStatusRequest;
import com.tomato.tomato_live.order.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import com.tomato.tomato_live.order.service.OrderTrackingService;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import java.util.UUID;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;
    private final OrderTrackingService trackingService;
    public OrderController(
            OrderService orderService,
            OrderTrackingService trackingService
    ) {
        this.orderService = orderService;
        this.trackingService = trackingService;
    }

    @PostMapping
    public ResponseEntity<OrderResponse> createOrder(
            Authentication authentication,
            @RequestHeader(value = "Idempotency-Key", required = false)
            String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request
    ) {
        OrderResponse response = orderService.createOrder(
                authentication.getName(),
                idempotencyKey,
                request
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<OrderResponse> getOrder(
            Authentication authentication,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(
                orderService.getOrder(authentication.getName(), id)
        );
    }

    @PostMapping("/{id}/status")
    public ResponseEntity<OrderResponse> updateOrderStatus(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateOrderStatusRequest request
    ) {
        return ResponseEntity.ok(
                orderService.updateOrderStatus(
                        authentication.getName(),
                        id,
                        request
                )
        );
    }
    @GetMapping(
            value = "/{id}/track",
            produces = MediaType.TEXT_EVENT_STREAM_VALUE
    )
    public SseEmitter trackOrder(
            Authentication authentication,
            @PathVariable UUID id
    ) {
        return trackingService.trackOrder(
                authentication.getName(),
                id
        );
    }
}
