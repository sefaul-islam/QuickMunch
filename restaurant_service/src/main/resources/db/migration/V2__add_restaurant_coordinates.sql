ALTER TABLE restaurants ADD COLUMN latitude NUMERIC(10, 7);
ALTER TABLE restaurants ADD COLUMN longitude NUMERIC(10, 7);

ALTER TABLE restaurant_applications ADD COLUMN latitude NUMERIC(10, 7);
ALTER TABLE restaurant_applications ADD COLUMN longitude NUMERIC(10, 7);
