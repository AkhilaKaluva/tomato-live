CREATE TABLE riders (
                        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                        user_id UUID NOT NULL UNIQUE REFERENCES app_users(id),
                        capacity INTEGER NOT NULL DEFAULT 2 CHECK (capacity > 0),
                        active BOOLEAN NOT NULL DEFAULT TRUE,
                        created_at TIMESTAMP WITH TIME ZONE NOT NULL
                            DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_riders_active ON riders(active);