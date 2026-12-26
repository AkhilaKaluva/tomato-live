
package com.tomato.tomato_live.order.service;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.connection.RedisListCommands.Direction;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class DispatchQueueService {

    public static final String DISPATCH_QUEUE = "orders:dispatch";
    public static final String PROCESSING_QUEUE = "orders:dispatch:processing";

    private final StringRedisTemplate redisTemplate;
    public static final String WAITING_FOR_RIDER =
            "orders:waiting-for-rider";
    public void markWaitingForRider(UUID orderId) {
        redisTemplate.opsForSet().add(
                WAITING_FOR_RIDER,
                orderId.toString()
        );
    }

    public void removeWaitingForRider(UUID orderId) {
        redisTemplate.opsForSet().remove(
                WAITING_FOR_RIDER,
                orderId.toString()
        );
    }

    public void requeueWaitingOrders() {

        var orderIds = redisTemplate.opsForSet()
                .members(WAITING_FOR_RIDER);

        if (orderIds == null || orderIds.isEmpty()) {
            return;
        }

        for (String orderId : orderIds) {
            redisTemplate.opsForSet().remove(
                    WAITING_FOR_RIDER,
                    orderId
            );

            redisTemplate.opsForList().leftPush(
                    DISPATCH_QUEUE,
                    orderId
            );
        }
    }
    public DispatchQueueService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public void enqueue(UUID orderId) {
        redisTemplate.opsForList().leftPush(
                DISPATCH_QUEUE,
                orderId.toString()
        );
    }

    public String dequeue() {
        return redisTemplate.opsForList().move(
                DISPATCH_QUEUE,
                Direction.RIGHT,
                PROCESSING_QUEUE,
                Direction.LEFT
        );
    }

    public void acknowledge(String orderId) {
        redisTemplate.opsForList().remove(
                PROCESSING_QUEUE,
                1,
                orderId
        );
    }

    public void retry(String orderId) {
        Long removed = redisTemplate.opsForList().remove(
                PROCESSING_QUEUE,
                1,
                orderId
        );

        if (removed != null && removed > 0) {
            redisTemplate.opsForList().leftPush(
                    DISPATCH_QUEUE,
                    orderId
            );
        }
    }

    public void recoverProcessingOrders() {
        List<String> processingOrders =
                redisTemplate.opsForList().range(
                        PROCESSING_QUEUE, 0, -1
                );

        if (processingOrders == null) {
            return;
        }

        for (String orderId : processingOrders) {
            retry(orderId);
        }
    }
}
