# Evaluation report

- Model: `ollama / qwen2.5-coder:7b`
- Date: 2026-12-21T11:59:15
- Machine: Linux, 12 CPU threads visible to the app

| Metric | Value |
|---|---|
| **Accuracy** | **44/50 (88.0%)** |
| Correct without a retry | 41/50 (82.0%) |
| LLM errors (counted as wrong) | 0 |
| Average attempts | 1.12 |
| Average time per question | 6.5 s |

| Difficulty | Accuracy |
|---|---|
| easy | 16/16 (100.0%) |
| medium | 19/20 (95.0%) |
| hard | 9/14 (64.3%) |

| Language | Accuracy |
|---|---|
| tr | 22/25 (88.0%) |
| en | 22/25 (88.0%) |

## Wrong answers (6)

### 28. On average, how many units (sum of quantities) does one order contain?

Reason: Different result: expected 1 rows x 1 columns, got 1 x 1

```sql
-- expected
SELECT AVG(units) FROM (SELECT order_id, SUM(quantity) AS units FROM order_items GROUP BY order_id) t
-- generated
SELECT AVG(quantity) AS average_units_per_order FROM order_items LIMIT 1000
```

### 39. 2025'te teslim edilen siparişlerin aylık toplam tutarını göster: ay numarası ve tutar, ay sırasına göre.

Reason: Different result: expected 12 rows x 2 columns, got 12 x 3 (row order matters)

```sql
-- expected
SELECT EXTRACT(MONTH FROM order_date) AS month, SUM(total_amount) FROM orders WHERE status = 'delivered' AND order_date >= '2025-01-01' AND order_date < '2026-01-01' GROUP BY EXTRACT(MONTH FROM order_date) ORDER BY month
-- generated
SELECT EXTRACT(YEAR FROM order_date) AS year, EXTRACT(MONTH FROM order_date) AS month, SUM(total_amount) AS total_amount FROM orders WHERE EXTRACT(YEAR FROM order_date) = 2025 GROUP BY year, month ORDER BY month LIMIT 1000
```

### 42. For each city, show the city and the average total spending per ordering user (first sum each user's orders, then average those sums).

Reason: Different result: expected 15 rows x 2 columns, got 15 x 2

```sql
-- expected
SELECT city, AVG(spent) FROM (SELECT u.id, u.city, SUM(o.total_amount) AS spent FROM users u JOIN orders o ON o.user_id = u.id GROUP BY u.id, u.city) t GROUP BY city
-- generated
SELECT u.city, AVG(o.total_amount) AS avg_spending FROM orders o JOIN users u ON u.id = o.user_id GROUP BY u.city LIMIT 1000
```

### 43. En az 8 farklı kategoriden ürün satın almış kaç kullanıcı var?

Reason: Different result: expected 1 rows x 1 columns, got 0 x 1

```sql
-- expected
SELECT COUNT(*) FROM (SELECT o.user_id FROM orders o JOIN order_items oi ON oi.order_id = o.id JOIN products p ON p.id = oi.product_id GROUP BY o.user_id HAVING COUNT(DISTINCT p.category_id) >= 8) t
-- generated
SELECT COUNT(DISTINCT user_id) FROM orders JOIN order_items ON order_items.order_id = orders.id JOIN products ON products.id = order_items.product_id JOIN categories ON categories.id = products.category_id GROUP BY orders.id HAVING COUNT(DISTINCT categories.id) >= 8 LIMIT 1000
```

### 47. 2025'in ilk çeyreğinde sipariş verip ikinci çeyreğinde hiç sipariş vermeyen kaç kullanıcı var?

Reason: Different result: expected 1 rows x 1 columns, got 1 x 1

```sql
-- expected
SELECT COUNT(*) FROM users u WHERE EXISTS (SELECT 1 FROM orders o WHERE o.user_id = u.id AND o.order_date >= '2025-01-01' AND o.order_date < '2025-04-01') AND NOT EXISTS (SELECT 1 FROM orders o WHERE o.user_id = u.id AND o.order_date >= '2025-04-01' AND o.order_date < '2025-07-01')
-- generated
SELECT COUNT(u.id) FROM users u WHERE NOT EXISTS (SELECT 1 FROM orders o WHERE o.user_id = u.id AND o.order_date >= '2025-01-01' AND o.order_date < '2025-04-01') AND EXISTS (SELECT 1 FROM orders o WHERE o.user_id = u.id AND o.order_date >= '2025-04-01' AND o.order_date < '2025-07-01') LIMIT 1000
```

### 50. For each month of 2025 show the month number, the number of orders and the change from the previous month (empty for January), ordered by month.

Reason: Different result: expected 12 rows x 3 columns, got 12 x 3 (row order matters)

```sql
-- expected
WITH monthly AS (SELECT EXTRACT(MONTH FROM order_date) AS month, COUNT(*) AS order_count FROM orders WHERE order_date >= '2025-01-01' AND order_date < '2026-01-01' GROUP BY EXTRACT(MONTH FROM order_date)) SELECT month, order_count, order_count - LAG(order_count) OVER (ORDER BY month) AS change FROM monthly ORDER BY month
-- generated
WITH monthly_orders AS (SELECT EXTRACT(MONTH FROM order_date) AS month_number, COUNT(*) AS order_count FROM orders WHERE EXTRACT(YEAR FROM order_date) = 2025 GROUP BY EXTRACT(MONTH FROM order_date)) SELECT mo1.month_number, mo1.order_count, (mo2.order_count - mo1.order_count) AS change_from_previous_month FROM monthly_orders mo1 LEFT JOIN monthly_orders mo2 ON mo2.month_number = mo1.month_number - 1 ORDER BY mo1.month_number LIMIT 1000
```
