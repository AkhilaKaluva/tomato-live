package com.tomato.tomato_live.order.event;

import com.tomato.tomato_live.order.service.DispatchQueueService;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class OrderDispatchListener {

    private final DispatchQueueService dispatchQueueService;

    public OrderDispatchListener(
            DispatchQueueService dispatchQueueService
    ) {
        this.dispatchQueueService = dispatchQueueService;
    }

    @TransactionalEventListener(
            phase = TransactionPhase.AFTER_COMMIT
    )
    public void handleOrderCreated(OrderCreatedEvent event) {

        dispatchQueueService.enqueue(event.orderId());
    }
}