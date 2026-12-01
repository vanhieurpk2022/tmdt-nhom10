-- Dữ liệu khởi tạo cho đồ án: chỉ điền ô trống, không sửa giá/ml hoặc kho ml xưởng đã nhập.
-- Giá/ml lấy mức đơn giá thấp nhất từ giá bán / dung tích hợp lệ.
UPDATE product p
JOIN (
    SELECT product_id,
           ROUND(MIN(CASE WHEN price > 0 THEN price / mil WHEN base_price > 0 THEN base_price / mil END), 4) AS rate_per_ml,
           SUM(CASE WHEN stock_quantity > 0 THEN CAST(stock_quantity AS DECIMAL(19,4)) * mil ELSE 0 END) AS stock_ml
    FROM product_mil
    WHERE mil > 0
    GROUP BY product_id
) seed ON seed.product_id = p.id
SET p.mixing_price_per_ml = CASE WHEN p.mixing_price_per_ml IS NULL THEN seed.rate_per_ml ELSE p.mixing_price_per_ml END,
    p.mixing_stock_ml = CASE WHEN p.mixing_stock_ml IS NULL THEN seed.stock_ml ELSE p.mixing_stock_ml END
WHERE p.product_type = 'NORMAL' OR p.product_type IS NULL;

-- Sản phẩm chưa có dữ liệu kho được khởi tạo 0 ml, xưởng có thể nhập kho phối riêng sau.
UPDATE product SET mixing_stock_ml = 0 WHERE mixing_stock_ml IS NULL;
