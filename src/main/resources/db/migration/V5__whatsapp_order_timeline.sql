CREATE SEQUENCE order_number_seq START 1;

ALTER TABLE orders ADD COLUMN order_number BIGINT;
ALTER TABLE orders ADD COLUMN buyer_account_id UUID;
ALTER TABLE orders ADD COLUMN buyer_name VARCHAR(120);
ALTER TABLE orders ADD COLUMN delivery_street VARCHAR(200);
ALTER TABLE orders ADD COLUMN delivery_number VARCHAR(50);
ALTER TABLE orders ADD COLUMN delivery_locality VARCHAR(120);
ALTER TABLE orders ADD COLUMN delivery_postal_code VARCHAR(20);
ALTER TABLE orders ADD COLUMN delivery_province VARCHAR(120);
ALTER TABLE orders ADD COLUMN delivery_notes VARCHAR(500);
ALTER TABLE orders ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

UPDATE orders SET order_number = nextval('order_number_seq') WHERE order_number IS NULL;
UPDATE orders
SET buyer_account_id = '00000000-0000-0000-0000-000000000000'
WHERE buyer_account_id IS NULL;

ALTER TABLE orders ALTER COLUMN order_number SET NOT NULL;
ALTER TABLE orders ALTER COLUMN buyer_account_id SET NOT NULL;
ALTER TABLE orders ADD CONSTRAINT orders_order_number_key UNIQUE (order_number);

ALTER TABLE orders ALTER COLUMN total DROP NOT NULL;
ALTER TABLE orders ALTER COLUMN currency DROP NOT NULL;

ALTER TABLE orders DROP CONSTRAINT orders_status_check;
UPDATE orders SET status = 'PLACED' WHERE status NOT IN ('PLACED', 'PREPARING', 'SHIPPED', 'RECEIVED');
ALTER TABLE orders ADD CONSTRAINT orders_status_check
    CHECK (status IN ('PLACED', 'PREPARING', 'SHIPPED', 'RECEIVED'));

ALTER TABLE order_items ADD COLUMN name VARCHAR(200);
UPDATE order_items SET name = '' WHERE name IS NULL;
ALTER TABLE order_items ALTER COLUMN name SET NOT NULL;

CREATE TABLE order_timeline (
    order_id UUID NOT NULL,
    event_type VARCHAR(20) NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    actor_role VARCHAR(10) NOT NULL,
    CONSTRAINT order_timeline_pk PRIMARY KEY (order_id, event_type),
    CONSTRAINT order_timeline_order_fk FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE CASCADE,
    CONSTRAINT order_timeline_event_type_check
        CHECK (event_type IN ('PLACED', 'PREPARING', 'SHIPPED', 'RECEIVED')),
    CONSTRAINT order_timeline_actor_role_check CHECK (actor_role IN ('BUYER', 'SELLER'))
);

INSERT INTO order_timeline (order_id, event_type, occurred_at, actor_role)
SELECT o.id, 'PLACED', o.created_at, 'BUYER'
FROM orders o
WHERE NOT EXISTS (
    SELECT 1 FROM order_timeline t WHERE t.order_id = o.id AND t.event_type = 'PLACED'
);

CREATE INDEX orders_buyer_account_id_created_at_idx
    ON orders (buyer_account_id, created_at DESC);

CREATE INDEX orders_tenant_id_created_at_idx
    ON orders (tenant_id, created_at DESC);
