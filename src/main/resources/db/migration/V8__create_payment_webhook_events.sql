CREATE TABLE payment_webhook_events (
                                        id BIGSERIAL PRIMARY KEY,
                                        event_id VARCHAR(150) NOT NULL UNIQUE,
                                        event_type VARCHAR(100) NOT NULL,
                                        order_id UUID NOT NULL REFERENCES orders(id),
                                        processed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_payment_webhook_order
    ON payment_webhook_events(order_id);