ALTER TABLE orders ADD COLUMN pickup_address VARCHAR(500);
ALTER TABLE orders ADD COLUMN pickup_latitude NUMERIC(10, 7);
ALTER TABLE orders ADD COLUMN pickup_longitude NUMERIC(10, 7);
