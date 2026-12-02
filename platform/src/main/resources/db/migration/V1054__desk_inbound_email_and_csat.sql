-- Desk: replies by email, and customer satisfaction ratings.

-- Every email handed to the inbound endpoint is recorded by its message id, so a provider that delivers the same message
-- twice cannot add a second comment or reopen a ticket twice.
CREATE TABLE desk_inbound_messages (
    message_id  VARCHAR(500) NOT NULL,
    ticket_id   UUID,
    outcome     VARCHAR(30)  NOT NULL,
    received_at TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_desk_inbound_messages PRIMARY KEY (message_id)
);
CREATE INDEX idx_desk_inbound_received ON desk_inbound_messages (received_at);

-- One rating per ticket (the customer may change it). Ratings are 1 (very unhappy) to 5 (very happy).
CREATE TABLE desk_csat (
    ticket_id UUID        NOT NULL REFERENCES desk_tickets(id) ON DELETE CASCADE,
    tenant_id UUID        NOT NULL,
    rating    SMALLINT    NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment   VARCHAR(1000),
    rated_at  TIMESTAMP   NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_desk_csat PRIMARY KEY (ticket_id)
);
CREATE INDEX idx_desk_csat_tenant ON desk_csat (tenant_id, rated_at DESC);
