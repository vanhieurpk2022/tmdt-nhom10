-- V5 tạo 56 đơn lịch sử demo (101..156) nhưng chưa lưu ngày hoàn tất.
-- Bổ sung lịch giao mô phỏng 1..4 ngày; created_at là giờ Việt Nam,
-- delivered_at / expected_delivery_at lưu UTC giống luồng xử lý đơn hiện tại.
-- Nhận diện đúng mẫu V5 và chỉ điền trường trống, không suy diễn ngày cho đơn nhập tay.
UPDATE orders
SET delivered_at = DATE_SUB(
        DATE_ADD(created_at, INTERVAL (1 + MOD(id - 101, 4)) DAY), INTERVAL 7 HOUR),
    expected_delivery_at = COALESCE(expected_delivery_at,
        DATE_SUB(DATE_ADD(created_at, INTERVAL 3 DAY), INTERVAL 7 HOUR))
WHERE id BETWEEN 101 AND 156
  AND user_id = 1 + MOD(id - 101, 5)
  AND created_at = DATE_ADD('2026-10-01 10:30:00', INTERVAL MOD(id - 101, 28) DAY)
  AND status = 'DELIVERED'
  AND payment_method = 'COD'
  AND payment_status = 'PAID'
  AND checkout_key IS NULL
  AND stock_held = 0
  AND delivered_at IS NULL;
