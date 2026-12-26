package com.tomato.tomato_live.payment.controller;

import com.tomato.tomato_live.payment.service.PaymentWebhookService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/payments")
public class PaymentWebhookController {

    private final PaymentWebhookService paymentWebhookService;

    public PaymentWebhookController(
            PaymentWebhookService paymentWebhookService
    ) {
        this.paymentWebhookService = paymentWebhookService;
    }

    @PostMapping("/webhook")
    public ResponseEntity<Map<String, String>> handleWebhook(
            @RequestBody String rawBody,
            @RequestHeader(value = "X-Signature", required = false)
            String signature
    ) {
        paymentWebhookService.verifySignature(rawBody, signature);

        String result = paymentWebhookService.processPayment(rawBody);

        return ResponseEntity.ok(Map.of(
                "message", result
        ));
    }
}