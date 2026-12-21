-- Synthetic e-commerce data. setseed makes random() repeatable within this session.
-- Shape of the data (used by the evaluation set):
--   * 500 users, but only users 1..450 ever place orders (50 users without orders)
--   * 200 products, but only products 1..190 are ever ordered (10 never ordered)
--   * 5000 orders during 2025, each with 1-4 line items; ~20% of items sold at a 10% discount
SELECT setseed(0.42);

INSERT INTO categories (name)
VALUES ('Elektronik'), ('Giyim'), ('Ev & Yaşam'), ('Kitap'), ('Spor'),
       ('Kozmetik'), ('Oyuncak'), ('Süpermarket'), ('Ayakkabı'), ('Bahçe');

-- 25 first names x 20 last names = 500 unique full names
INSERT INTO users (full_name, email, city, signup_date)
SELECT n.first_names[1 + (g % 25)] || ' ' || n.last_names[1 + (g / 25)],
       'user' || (g + 1) || '@example.com',
       n.cities[1 + floor(random() * 15)::int],
       DATE '2023-01-01' + floor(random() * 911)::int
FROM generate_series(0, 499) AS g,
     (SELECT ARRAY ['Ahmet', 'Mehmet', 'Ayşe', 'Fatma', 'Mustafa', 'Emine', 'Ali', 'Zeynep', 'Hüseyin', 'Elif',
                    'Murat', 'Merve', 'Emre', 'Esra', 'Burak', 'Selin', 'Can', 'Deniz', 'Oğuz', 'Gizem',
                    'Kerem', 'Ece', 'Serkan', 'Büşra', 'Tolga'] AS first_names,
             ARRAY ['Yılmaz', 'Kaya', 'Demir', 'Şahin', 'Çelik', 'Yıldız', 'Yıldırım', 'Öztürk', 'Aydın', 'Özdemir',
                    'Arslan', 'Doğan', 'Kılıç', 'Aslan', 'Çetin', 'Kara', 'Koç', 'Kurt', 'Özkan', 'Şimşek'] AS last_names,
             ARRAY ['İstanbul', 'Ankara', 'İzmir', 'Bursa', 'Antalya', 'Adana', 'Konya', 'Gaziantep',
                    'Kayseri', 'Eskişehir', 'Trabzon', 'Samsun', 'Mersin', 'Diyarbakır', 'Denizli'] AS cities) AS n
ORDER BY g;

-- 40 product types x 5 brands = 200 unique products
INSERT INTO products (name, category_id, price, stock)
SELECT b.brand || ' ' || i.item,
       i.category_id,
       round((i.min_price + random() * (i.max_price - i.min_price))::numeric, 2),
       CASE WHEN random() < 0.08 THEN 0 ELSE 1 + floor(random() * 250)::int END
FROM (VALUES (1, 'Akıllı Telefon', 6000, 40000),
             (1, 'Dizüstü Bilgisayar', 15000, 60000),
             (1, 'Kablosuz Kulaklık', 500, 6000),
             (1, 'Akıllı Saat', 1500, 12000),
             (2, 'Tişört', 150, 900),
             (2, 'Kot Pantolon', 400, 2500),
             (2, 'Mont', 900, 6000),
             (2, 'Kazak', 300, 1800),
             (3, 'Nevresim Takımı', 400, 2500),
             (3, 'Kahve Makinesi', 1500, 15000),
             (3, 'Masa Lambası', 200, 1500),
             (3, 'Tencere Seti', 800, 6000),
             (4, 'Roman', 60, 450),
             (4, 'Çocuk Kitabı', 40, 300),
             (4, 'Tarih Kitabı', 80, 600),
             (4, 'Yemek Kitabı', 100, 700),
             (5, 'Koşu Bandı', 8000, 45000),
             (5, 'Yoga Matı', 150, 1200),
             (5, 'Dambıl Seti', 400, 3500),
             (5, 'Bisiklet', 4000, 30000),
             (6, 'Parfüm', 400, 4500),
             (6, 'Nemlendirici Krem', 80, 900),
             (6, 'Şampuan', 50, 400),
             (6, 'Ruj', 100, 1100),
             (7, 'Yapboz', 80, 700),
             (7, 'Oyuncak Araba', 100, 1500),
             (7, 'Peluş Ayı', 120, 900),
             (7, 'Lego Seti', 400, 5000),
             (8, 'Zeytinyağı', 150, 700),
             (8, 'Türk Kahvesi', 60, 350),
             (8, 'Bal', 120, 800),
             (8, 'Makarna Paketi', 20, 120),
             (9, 'Spor Ayakkabı', 900, 6000),
             (9, 'Bot', 1200, 7000),
             (9, 'Terlik', 100, 600),
             (9, 'Klasik Ayakkabı', 1000, 5500),
             (10, 'Çim Biçme Makinesi', 4000, 20000),
             (10, 'Bahçe Hortumu', 150, 900),
             (10, 'Saksı Seti', 100, 800),
             (10, 'Mangal', 600, 5000)) AS i (category_id, item, min_price, max_price)
CROSS JOIN (VALUES (1, 'Nova'), (2, 'Atlas'), (3, 'Vega'), (4, 'Orion'), (5, 'Lumo')) AS b (ord, brand)
ORDER BY i.category_id, i.item, b.ord;

INSERT INTO orders (user_id, order_date, status)
SELECT 1 + floor(random() * 450)::int,
       date_trunc('second', TIMESTAMP '2025-01-01' + random() * INTERVAL '364 days 23 hours'),
       CASE
           WHEN s.r < 0.60 THEN 'delivered'
           WHEN s.r < 0.75 THEN 'shipped'
           WHEN s.r < 0.85 THEN 'pending'
           WHEN s.r < 0.95 THEN 'cancelled'
           ELSE 'returned'
       END
FROM (SELECT g, random() AS r FROM generate_series(1, 5000) AS g) AS s
ORDER BY s.g;

-- The o.id * 0 term makes the series correlated, so each order gets its own item count.
INSERT INTO order_items (order_id, product_id, quantity, unit_price)
SELECT o.id, p.id, x.quantity, round(p.price * x.factor, 2)
FROM orders AS o
CROSS JOIN LATERAL (
    SELECT 1 + floor(random() * 190)::int AS product_id,
           1 + floor(random() * 3)::int   AS quantity,
           CASE WHEN random() < 0.2 THEN 0.9 ELSE 1.0 END AS factor
    FROM generate_series(1, 1 + floor(random() * 4)::int + o.id * 0)
) AS x
JOIN products AS p ON p.id = x.product_id
ORDER BY o.id;

UPDATE orders AS o
SET total_amount = t.total
FROM (SELECT order_id, sum(quantity * unit_price) AS total FROM order_items GROUP BY order_id) AS t
WHERE t.order_id = o.id;
