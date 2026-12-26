
CREATE TABLE restaurants (
                             id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                             owner_user_id UUID NOT NULL REFERENCES app_users(id),
                             name VARCHAR(150) NOT NULL,
                             address VARCHAR(500) NOT NULL,
                             latitude DOUBLE PRECISION,
                             longitude DOUBLE PRECISION,
                             active BOOLEAN NOT NULL DEFAULT TRUE,
                             created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_restaurants_owner
    ON restaurants(owner_user_id);

CREATE TABLE orders (
                        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                        customer_id UUID NOT NULL REFERENCES app_users(id),
                        restaurant_id UUID NOT NULL REFERENCES restaurants(id),

                        status VARCHAR(30) NOT NULL DEFAULT 'PLACED'
                            CHECK (status IN (
                                              'PLACED', 'ACCEPTED', 'READY',
                                              'PICKED_UP', 'DELIVERED', 'CANCELLED'
                                )),

                        payment_status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
                            CHECK (payment_status IN ('PENDING', 'PAID', 'FAILED')),

                        total NUMERIC(12, 2) NOT NULL CHECK (total >= 0),
                        idempotency_key VARCHAR(128) NOT NULL,
                        delivery_address VARCHAR(500) NOT NULL,
                        delivery_latitude DOUBLE PRECISION,
                        delivery_longitude DOUBLE PRECISION,

                        created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

                        CONSTRAINT uq_order_customer_idempotency
                            UNIQUE (customer_id, idempotency_key)
);

CREATE INDEX idx_orders_customer
    ON orders(customer_id, created_at DESC);

CREATE INDEX idx_orders_restaurant
    ON orders(restaurant_id, status);
