
package com.tomato.tomato_live.order.service;

import com.tomato.tomato_live.order.dto.OrderTrackingResponse;
import com.tomato.tomato_live.order.entity.Order;
import com.tomato.tomato_live.order.entity.OrderStatus;
import com.tomato.tomato_live.order.repository.OrderRepository;
import com.tomato.tomato_live.rider.service.RiderLocationService;

import jakarta.annotation.PreDestroy;
import org.springframework.data.geo.Point;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class OrderTrackingService {

    private final OrderService orderService;
    private final OrderRepository orderRepository;
    private final RiderLocationService riderLocationService;

    private final ScheduledExecutorService scheduler =
            Executors.newScheduledThreadPool(4);

    public OrderTrackingService(
            OrderService orderService,
            OrderRepository orderRepository,
            RiderLocationService riderLocationService
    ) {
        this.orderService = orderService;
        this.orderRepository = orderRepository;
        this.riderLocationService = riderLocationService;
    }

    public SseEmitter trackOrder(String email, UUID orderId) {

        // Validate authorization before opening the SSE connection.
        orderService.getOrder(email, orderId);

        SseEmitter emitter = new SseEmitter(30 * 60 * 1000L);

        AtomicBoolean closed = new AtomicBoolean(false);

        AtomicReference<ScheduledFuture<?>> future =
                new AtomicReference<>();

        Runnable cleanup = () -> {
            closed.set(true);

            ScheduledFuture<?> task = future.get();

            if (task != null) {
                task.cancel(false);
            }
        };

        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(error -> cleanup.run());

        Runnable sendUpdate = () -> {

            if (closed.get()) {
                return;
            }

            try {
                Order order = orderRepository.findById(orderId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Order not found"
                                )
                        );

                UUID riderId = order.getAssignedRiderId();

                Double latitude = null;
                Double longitude = null;

                if (riderId != null) {
                    Point location =
                            riderLocationService.getLocation(riderId);

                    if (location != null) {
                        latitude = location.getY();
                        longitude = location.getX();
                    }
                }

                OrderTrackingResponse response =
                        new OrderTrackingResponse(
                                order.getId(),
                                order.getStatus().name(),
                                riderId,
                                latitude,
                                longitude,
                                Instant.now()
                        );

                emitter.send(
                        SseEmitter.event()
                                .name("tracking")
                                .data(response)
                );

                // Stop streaming after a terminal status.
                if (order.getStatus() == OrderStatus.DELIVERED
                        || order.getStatus() == OrderStatus.CANCELLED) {

                    cleanup.run();
                    emitter.complete();
                }

            } catch (Exception exception) {

                cleanup.run();
                emitter.completeWithError(exception);
            }
        };

        // Send the first update immediately.
        sendUpdate.run();

        // Send subsequent updates every 5 seconds.
        if (!closed.get()) {

            ScheduledFuture<?> task =
                    scheduler.scheduleAtFixedRate(
                            sendUpdate,
                            5,
                            5,
                            TimeUnit.SECONDS
                    );

            future.set(task);

            if (closed.get()) {
                task.cancel(false);
            }
        }

        return emitter;
    }

    @PreDestroy
    public void shutdown() {
        scheduler.shutdownNow();
    }
}
