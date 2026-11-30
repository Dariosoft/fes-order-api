ALTER TABLE orders DROP CONSTRAINT orders_status_check;

ALTER TABLE orders ADD CONSTRAINT orders_status_check
    CHECK (status IN ('PENDING', 'STOCK_RESERVED', 'STOCK_REJECTED', 'PAID', 'CANCELLED'));
