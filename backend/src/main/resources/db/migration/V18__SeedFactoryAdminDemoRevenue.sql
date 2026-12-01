-- V18: Bổ sung số liệu demo (29/10/2026 - 30/11/2026) cho dashboard Admin và xưởng Labcos.
--  * ~240 đơn mới (id 1801..2040), Labcos chiếm ~60%, còn lại chia cho các xưởng ACTIVE khác.
--  * Xu hướng tăng dần theo ngày, ~85% đã giao, ~10% hủy, các đơn 3 ngày cuối đang xử lý/giao.
--  * Một số khoản hoàn tiền một phần (SUCCEEDED) và biên nhận giải ngân cho từng xưởng.
--  * Gắn tài khoản factory@labcos.vn (id = 8) vào xưởng Labcos (id = 1) nếu chưa gắn.
-- Giá lấy từ product_mil.price nên khớp giá thật của sản phẩm. Script chạy lại an toàn (NOT EXISTS).
-- delivered_at / cancelled_at lưu UTC (giống luồng hiện tại), created_at là giờ Việt Nam.

UPDATE `user` SET factory_id = 1, factory_role = 'OWNER'
WHERE id = 8 AND factory_id IS NULL AND EXISTS (SELECT 1 FROM factory WHERE id = 1);

SET @other_cnt := (SELECT COUNT(*) FROM factory WHERE id <> 1 AND factory_status = 'ACTIVE');

-- ---------- 1. Dãy số 1..240 ----------
DROP TEMPORARY TABLE IF EXISTS v18_seq;
CREATE TEMPORARY TABLE v18_seq (n INT PRIMARY KEY);
INSERT INTO v18_seq (n)
SELECT a.d + 10 * b.d + 100 * c.d
FROM (SELECT 0 d UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4
      UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) a
CROSS JOIN (SELECT 0 d UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4
      UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) b
CROSS JOIN (SELECT 0 d UNION ALL SELECT 1 UNION ALL SELECT 2) c
WHERE a.d + 10 * b.d + 100 * c.d BETWEEN 1 AND 240;

-- ---------- 2. Khung đơn hàng ----------
DROP TEMPORARY TABLE IF EXISTS v18_order;
CREATE TEMPORARY TABLE v18_order (
    n INT PRIMARY KEY,
    day_idx INT NOT NULL,
    user_id BIGINT NOT NULL,
    factory_id BIGINT NOT NULL,
    created_at DATETIME NOT NULL,
    status VARCHAR(32) NOT NULL,
    payment_method VARCHAR(16) NULL,
    payment_status VARCHAR(32) NULL,
    delivered_at DATETIME NULL,
    cancel_reason VARCHAR(32) NULL
);

INSERT INTO v18_order (n, day_idx, user_id, factory_id, created_at, status)
SELECT t.n, t.day_idx, 1 + MOD(t.n, 5),
       CASE WHEN MOD(t.n, 10) < 6 OR @other_cnt = 0 THEN 1 ELSE COALESCE((
           SELECT f.id FROM factory f
           WHERE f.id <> 1 AND f.factory_status = 'ACTIVE'
             AND (SELECT COUNT(*) FROM factory g WHERE g.id < f.id AND g.id <> 1 AND g.factory_status = 'ACTIVE') = MOD(t.n, @other_cnt)
       ), 1) END,
       TIMESTAMP(DATE_ADD('2026-10-29', INTERVAL t.day_idx DAY), MAKETIME(8 + MOD(t.n * 7, 13), MOD(t.n * 13, 60), 0)),
       CASE WHEN t.day_idx >= 29 THEN ELT(1 + MOD(t.n, 5), 'PENDING', 'CONFIRMED', 'PROCESSING', 'SHIPPED', 'DELIVERING')
            WHEN MOD(t.n, 20) IN (17, 18) THEN 'CANCELLED'
            ELSE 'DELIVERED' END
FROM (SELECT n, LEAST(32, FLOOR(33 * POW(n / 240.0, 0.75))) AS day_idx FROM v18_seq) t;

UPDATE v18_order SET
    payment_method = CASE WHEN status = 'DELIVERED' AND MOD(n, 3) = 0 THEN 'VNPAY' ELSE 'COD' END,
    payment_status = CASE WHEN status = 'DELIVERED' THEN 'PAID' ELSE 'PENDING' END,
    delivered_at = CASE WHEN status = 'DELIVERED'
        THEN DATE_SUB(DATE_ADD(created_at, INTERVAL (1 + MOD(n, 4)) DAY), INTERVAL 7 HOUR) END,
    cancel_reason = CASE WHEN status = 'CANCELLED'
        THEN ELT(1 + MOD(n, 4), 'CUSTOMER_CHANGED_MIND', 'CHANGE_ADDRESS', 'OUT_OF_STOCK', 'DELIVERY_TIME_CONFLICT') END;

-- ---------- 3. Danh mục sản phẩm theo xưởng ----------
DROP TEMPORARY TABLE IF EXISTS v18_pool;
CREATE TEMPORARY TABLE v18_pool (
    factory_id BIGINT NOT NULL,
    slot INT NOT NULL,
    cnt INT NOT NULL,
    product_id BIGINT NOT NULL,
    product_mil_id BIGINT NOT NULL,
    price DOUBLE NOT NULL,
    PRIMARY KEY (factory_id, slot)
);

INSERT INTO v18_pool (factory_id, slot, cnt, product_id, product_mil_id, price)
SELECT p.factory_id,
       (SELECT COUNT(*) FROM product_mil m2 JOIN product p2 ON p2.id = m2.product_id
         WHERE p2.factory_id = p.factory_id AND m2.is_active = 1 AND m2.price > 0 AND m2.id <= pm.id),
       (SELECT COUNT(*) FROM product_mil m3 JOIN product p3 ON p3.id = m3.product_id
         WHERE p3.factory_id = p.factory_id AND m3.is_active = 1 AND m3.price > 0),
       p.id, pm.id, pm.price
FROM product_mil pm JOIN product p ON p.id = pm.product_id
WHERE p.factory_id IS NOT NULL AND pm.is_active = 1 AND pm.price > 0;

-- ---------- 4. Dòng sản phẩm (1-3 dòng/đơn, cùng một xưởng) ----------
DROP TEMPORARY TABLE IF EXISTS v18_item;
CREATE TEMPORARY TABLE v18_item (
    order_n INT NOT NULL,
    k INT NOT NULL,
    product_id BIGINT NOT NULL,
    product_mil_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    unit_price DOUBLE NOT NULL,
    PRIMARY KEY (order_n, k)
);

INSERT INTO v18_item (order_n, k, product_id, product_mil_id, quantity, unit_price)
SELECT o.n, ks.k, p.product_id, p.product_mil_id, 1 + MOD(o.n + ks.k, 3), p.price
FROM v18_order o
JOIN (SELECT 1 k UNION ALL SELECT 2 UNION ALL SELECT 3) ks
  ON ks.k = 1 OR (ks.k = 2 AND MOD(o.n, 3) <> 0) OR (ks.k = 3 AND MOD(o.n, 4) = 0)
JOIN v18_pool p ON p.factory_id = o.factory_id
               AND p.slot = 1 + MOD(o.n * 3 + ks.k * 5 + FLOOR(o.n / 7), p.cnt);

-- ---------- 5. Ghi vào bảng thật ----------
INSERT INTO orders (id, user_id, factory_id, status, subtotal_price, total_price, discount_amount, shipping_fee,
                    payment_method, payment_status, payable_amount_vnd, platform_fee_rate,
                    recipient_name, phone_number, shipping_address,
                    cancel_reason, cancelled_at, cancelled_by, delivered_at, expected_delivery_at, created_at, stock_held)
SELECT 1800 + o.n, o.user_id, o.factory_id, o.status, s.subtotal, s.subtotal + 20000, 0.0, 20000.0,
       o.payment_method, o.payment_status, CAST(s.subtotal + 20000 AS SIGNED), 0.08,
       CONCAT('Khách hàng ', o.user_id), CONCAT('090123456', o.user_id),
       ELT(1 + MOD(o.n, 5), 'TP. Hồ Chí Minh', 'Hà Nội', 'Đà Nẵng', 'Cần Thơ', 'Hải Phòng'),
       o.cancel_reason,
       CASE WHEN o.status = 'CANCELLED' THEN DATE_SUB(DATE_ADD(o.created_at, INTERVAL 2 HOUR), INTERVAL 7 HOUR) END,
       CASE WHEN o.status = 'CANCELLED' THEN 'CUSTOMER' END,
       o.delivered_at,
       DATE_SUB(DATE_ADD(o.created_at, INTERVAL 3 DAY), INTERVAL 7 HOUR),
       o.created_at, 0
FROM v18_order o
JOIN (SELECT order_n, SUM(quantity * unit_price) AS subtotal FROM v18_item GROUP BY order_n) s ON s.order_n = o.n
WHERE NOT EXISTS (SELECT 1 FROM orders x WHERE x.id = 1800 + o.n);

INSERT INTO order_item (id, quantity, unit_price, order_id, product_id, product_mil_id)
SELECT 5000 + i.order_n * 4 + i.k, i.quantity, i.unit_price, 1800 + i.order_n, i.product_id, i.product_mil_id
FROM v18_item i
WHERE EXISTS (SELECT 1 FROM orders x WHERE x.id = 1800 + i.order_n)
  AND NOT EXISTS (SELECT 1 FROM order_item y WHERE y.id = 5000 + i.order_n * 4 + i.k);

-- ---------- 6. Hoàn tiền một phần (~6% đơn đã giao) ----------
INSERT INTO refund (order_id, reason, status, amount_vnd, request_key, requested_by, processed_by,
                    created_at, processed_at, version)
SELECT o.id, 'Khách phản ánh hao hụt/đóng gói, hoàn một phần tiền hàng', 'SUCCEEDED',
       ROUND(o.subtotal_price * 0.3 / 1000) * 1000, CONCAT('v18-refund-', o.id), 'CUSTOMER', 'admin@oilia.vn',
       DATE_ADD(o.delivered_at, INTERVAL 1 DAY), DATE_ADD(o.delivered_at, INTERVAL 2 DAY), 0
FROM orders o
WHERE o.id BETWEEN 1801 AND 2040 AND o.status = 'DELIVERED' AND o.delivered_at IS NOT NULL
  AND MOD(o.id, 17) = 5
  AND NOT EXISTS (SELECT 1 FROM refund r WHERE r.order_id = o.id AND r.request_key = CONCAT('v18-refund-', o.id));

-- ---------- 7. Biên nhận giải ngân: đợt 1 (giao trước 07/11) và đợt 2 (07/11 - 21/11) ----------
INSERT INTO settlement_payment (factory_id, amount, gross_sales, platform_fee, platform_fee_rate,
                                bank_name, account_number, account_holder, transaction_code, note, disbursed_by, disbursed_at)
SELECT f.id, g.gross - ROUND(g.gross * 0.08), g.gross, ROUND(g.gross * 0.08), 0.08,
       'Vietcombank', CONCAT('00710', LPAD(f.id, 6, '0')), f.name,
       CONCAT('V18-PAYOUT-', f.id, '-1'), 'Giải ngân đợt 1 (demo)', 'admin@oilia.vn', '2026-11-08 10:00:00'
FROM factory f
JOIN (SELECT p.factory_id, SUM(oi.quantity * oi.unit_price) AS gross
      FROM order_item oi JOIN orders o ON o.id = oi.order_id JOIN product p ON p.id = oi.product_id
      WHERE o.status = 'DELIVERED' AND o.payment_status = 'PAID' AND o.delivered_at < '2026-11-06 17:00:00'
      GROUP BY p.factory_id) g ON g.factory_id = f.id
WHERE g.gross > 0
  AND NOT EXISTS (SELECT 1 FROM settlement_payment sp WHERE sp.transaction_code = CONCAT('V18-PAYOUT-', f.id, '-1'));

INSERT INTO settlement_payment (factory_id, amount, gross_sales, platform_fee, platform_fee_rate,
                                bank_name, account_number, account_holder, transaction_code, note, disbursed_by, disbursed_at)
SELECT f.id, g.gross - ROUND(g.gross * 0.08), g.gross, ROUND(g.gross * 0.08), 0.08,
       'Vietcombank', CONCAT('00710', LPAD(f.id, 6, '0')), f.name,
       CONCAT('V18-PAYOUT-', f.id, '-2'), 'Giải ngân đợt 2 (demo)', 'admin@oilia.vn', '2026-11-22 10:00:00'
FROM factory f
JOIN (SELECT p.factory_id, SUM(oi.quantity * oi.unit_price) AS gross
      FROM order_item oi JOIN orders o ON o.id = oi.order_id JOIN product p ON p.id = oi.product_id
      WHERE o.status = 'DELIVERED' AND o.payment_status = 'PAID'
        AND o.delivered_at >= '2026-11-06 17:00:00' AND o.delivered_at < '2026-11-20 17:00:00'
      GROUP BY p.factory_id) g ON g.factory_id = f.id
WHERE g.gross > 0
  AND NOT EXISTS (SELECT 1 FROM settlement_payment sp WHERE sp.transaction_code = CONCAT('V18-PAYOUT-', f.id, '-2'));

DROP TEMPORARY TABLE IF EXISTS v18_item;
DROP TEMPORARY TABLE IF EXISTS v18_pool;
DROP TEMPORARY TABLE IF EXISTS v18_order;
DROP TEMPORARY TABLE IF EXISTS v18_seq;

