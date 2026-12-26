package com.tomato.tomato_live.payment.repository;

import com.tomato.tomato_live.payment.entity.PaymentWebhookEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentWebhookEventRepository
        extends JpaRepository<PaymentWebhookEvent, Long> {

    boolean existsByEventId(String eventId);
}