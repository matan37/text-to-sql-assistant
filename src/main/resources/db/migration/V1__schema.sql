CREATE TABLE categories (
    id   SERIAL PRIMARY KEY,
    name TEXT NOT NULL UNIQUE
);
COMMENT ON TABLE categories IS 'Product categories';
COMMENT ON COLUMN categories.name IS 'Category name in Turkish';

CREATE TABLE users (
    id          SERIAL PRIMARY KEY,
    full_name   TEXT NOT NULL,
    email       TEXT NOT NULL UNIQUE,
    city        TEXT NOT NULL,
    signup_date DATE NOT NULL
);
COMMENT ON TABLE users IS 'Registered customers';
COMMENT ON COLUMN users.city IS 'City in Turkey, Turkish spelling';
COMMENT ON COLUMN users.signup_date IS 'Date the customer registered';

CREATE TABLE products (
    id          SERIAL PRIMARY KEY,
    name        TEXT NOT NULL UNIQUE,
    category_id INT NOT NULL REFERENCES categories (id),
    price       NUMERIC(10, 2) NOT NULL CHECK (price >= 0),
    stock       INT NOT NULL CHECK (stock >= 0)
);
COMMENT ON TABLE products IS 'Products for sale';
COMMENT ON COLUMN products.price IS 'Current list price in Turkish lira (TL)';
COMMENT ON COLUMN products.stock IS 'Units currently in stock';

CREATE TABLE orders (
    id           SERIAL PRIMARY KEY,
    user_id      INT NOT NULL REFERENCES users (id),
    order_date   TIMESTAMP NOT NULL,
    status       TEXT NOT NULL CHECK (status IN ('pending', 'shipped', 'delivered', 'cancelled', 'returned')),
    total_amount NUMERIC(12, 2) NOT NULL DEFAULT 0
);
COMMENT ON TABLE orders IS 'Customer orders';
COMMENT ON COLUMN orders.order_date IS 'When the order was placed';
COMMENT ON COLUMN orders.total_amount IS 'Order total in TL = sum of quantity * unit_price of its items';

CREATE TABLE order_items (
    id         SERIAL PRIMARY KEY,
    order_id   INT NOT NULL REFERENCES orders (id),
    product_id INT NOT NULL REFERENCES products (id),
    quantity   INT NOT NULL CHECK (quantity > 0),
    unit_price NUMERIC(10, 2) NOT NULL CHECK (unit_price >= 0)
);
COMMENT ON TABLE order_items IS 'Line items of an order';
COMMENT ON COLUMN order_items.unit_price IS 'Price per unit actually paid in TL (can be lower than products.price when discounted)';

CREATE INDEX idx_users_city ON users (city);
CREATE INDEX idx_products_category ON products (category_id);
CREATE INDEX idx_orders_user ON orders (user_id);
CREATE INDEX idx_orders_date ON orders (order_date);
CREATE INDEX idx_order_items_order ON order_items (order_id);
CREATE INDEX idx_order_items_product ON order_items (product_id);
