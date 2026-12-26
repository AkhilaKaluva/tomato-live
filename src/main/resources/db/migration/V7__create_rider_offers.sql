ALTER TABLE orders
    ADD COLUMN assigned_rider_id UUID;

ALTER TABLE orders
    ADD CONSTRAINT fk_orders_assigned_rider
        FOREIGN KEY (assigned_rider_id)
            REFERENCES riders(id);

CREATE INDEX idx_orders_assigned_rider
    ON orders(assigned_rider_id);

CREATE TABLE rider_offers (
                              id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

                              order_id UUID NOT NULL REFERENCES orders(id),
                              rider_id UUID NOT NULL REFERENCES riders(id),

                              status VARCHAR(20) NOT NULL DEFAULT 'PENDING',

                              expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
                              responded_at TIMESTAMP WITH TIME ZONE,

                              created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

                              CONSTRAINT uq_rider_offer_order_rider
                                  UNIQUE (order_id, rider_id),

                              CONSTRAINT chk_rider_offer_status
                                  CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'EXPIRED'))
);

CREATE INDEX idx_rider_offers_rider_status
    ON rider_offers(rider_id, status);

CREATE INDEX idx_rider_offers_order_status
    ON rider_offers(order_id, status);