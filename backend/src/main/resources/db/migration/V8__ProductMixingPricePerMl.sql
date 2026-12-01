-- Giá phối theo ml do xưởng cấu hình, không suy ra từ giá biến thể bán lẻ.
-- NULL: sản phẩm chưa được cấu hình để làm nguyên liệu phối hương.
SET @add_mixing_price = IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = DATABASE() AND table_name = 'product' AND column_name = 'mixing_price_per_ml') = 0,
    'ALTER TABLE product ADD COLUMN mixing_price_per_ml DECIMAL(19, 4) NULL',
    'SELECT 1'
);
PREPARE mixing_price_statement FROM @add_mixing_price;
EXECUTE mixing_price_statement;
DEALLOCATE PREPARE mixing_price_statement;
