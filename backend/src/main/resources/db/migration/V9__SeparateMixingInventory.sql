-- Kho phối tính theo ml, không dùng số chai của các biến thể bán lẻ.
SET @add_mixing_stock = IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = DATABASE() AND table_name = 'product' AND column_name = 'mixing_stock_ml') = 0,
    'ALTER TABLE product ADD COLUMN mixing_stock_ml DECIMAL(19,4) NULL', 'SELECT 1'
);
PREPARE mixing_stock_statement FROM @add_mixing_stock;
EXECUTE mixing_stock_statement;
DEALLOCATE PREPARE mixing_stock_statement;

CREATE TABLE IF NOT EXISTS mixing_inventory_allocation (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    volume_ml DECIMAL(19,4) NOT NULL,
    CONSTRAINT fk_mixing_allocation_order FOREIGN KEY (order_id) REFERENCES orders(id),
    CONSTRAINT fk_mixing_allocation_product FOREIGN KEY (product_id) REFERENCES product(id)
);
