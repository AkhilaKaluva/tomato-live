package com.tomato.tomato_live.payment.service;


import com.tomato.tomato_live.order.entity.Order;
import com.tomato.tomato_live.order.entity.PaymentStatus;
import com.tomato.tomato_live.order.repository.OrderRepository;
import com.tomato.tomato_live.payment.entity.PaymentWebhookEvent;
import com.tomato.tomato_live.payment.repository.PaymentWebhookEventRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.UUID;

@Service
public class PaymentWebhookService {

    private final OrderRepository orderRepository;
    private final PaymentWebhookEventRepository eventRepository;
    private final JsonMapper objectMapper;
    private final String webhookSecret;

    public PaymentWebhookService(
            OrderRepository orderRepository,
            PaymentWebhookEventRepository eventRepository,
            JsonMapper objectMapper,
            @Value("${app.payment.webhook.secret}") String webhookSecret
    ) {
        this.orderRepository = orderRepository;
        this.eventRepository = eventRepository;
        this.objectMapper = objectMapper;
        this.webhookSecret = webhookSecret;
    }

    public void verifySignature(String rawBody, String signatureHeader) {

        if (signatureHeader == null || signatureHeader.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Missing webhook signature"
            );
        }

        String timestamp = null;
        String receivedSignature = null;

        for (String part : signatureHeader.split(",")) {
            String[] pair = part.trim().split("=", 2);

            if (pair.length != 2) continue;

            if (pair[0].equals("t")) {
                timestamp = pair[1];
            } else if (pair[0].equals("v1")) {
                receivedSignature = pair[1];
            }
        }

        if (timestamp == null || receivedSignature == null) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Invalid signature format"
            );
        }

        long timestampValue;

        try {
            timestampValue = Long.parseLong(timestamp);
        } catch (NumberFormatException exception) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Invalid timestamp"
            );
        }

        if (Math.abs(Instant.now().getEpochSecond() - timestampValue) > 300) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Webhook timestamp expired"
            );
        }

        try {
            String signedPayload = timestamp + "." + rawBody;

            Mac mac = Mac.getInstance("HmacSHA256");

            mac.init(new SecretKeySpec(
                    webhookSecret.getBytes(StandardCharsets.UTF_8),
                    "HmacSHA256"
            ));

            byte[] expected = mac.doFinal(
                    signedPayload.getBytes(StandardCharsets.UTF_8)
            );

            byte[] received = java.util.HexFormat.of().parseHex(
                    receivedSignature
            );

            if (!MessageDigest.isEqual(expected, received)) {
                throw new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Invalid webhook signature"
                );
            }

        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Signature verification failed"
            );
        }
    }

    @Transactional
    public String processPayment(String rawBody) {

        try {
            JsonNode root = objectMapper.readTree(rawBody);

            String eventId = root.path("id").asText(null);
            String eventType = root.path("type").asText(null);
            JsonNode data = root.path("data");

            String orderIdText = data.path("order_id").asText(null);
            JsonNode amountNode = data.get("amount");

            if (eventId == null || eventId.isBlank()
                    || eventType == null
                    || orderIdText == null
                    || amountNode == null
                    || !amountNode.isNumber()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Invalid payment event payload"
                );
            }

            if (!eventType.equals("payment.succeeded")) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Unsupported payment event"
                );
            }

            if (eventRepository.existsByEventId(eventId)) {
                return "Event already processed";
            }

            UUID orderId;

            try {
                orderId = UUID.fromString(orderIdText);
            } catch (IllegalArgumentException exception) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Invalid order ID"
                );
            }

            Order order = orderRepository.findByIdForUpdate(orderId)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND, "Order not found"
                    ));

            BigDecimal receivedAmount = amountNode.decimalValue();

            if (order.getTotal().compareTo(receivedAmount) != 0) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Payment amount mismatch"
                );
            }

            if (order.getPaymentStatus() != PaymentStatus.PENDING) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT, "Order payment is not pending"
                );
            }

            order.setPaymentStatus(PaymentStatus.PAID);
            orderRepository.save(order);

            eventRepository.saveAndFlush(
                    new PaymentWebhookEvent(eventId, eventType, orderId)
            );

            return "Payment successful";

        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid payment webhook payload"
            );
        }
    }
}