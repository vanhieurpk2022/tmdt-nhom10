-- Tương thích cả DB cũ và schema mới do Hibernate vừa khởi tạo.
SET @report_ddl = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='orders' AND column_name='platform_fee_rate')=0,
    'ALTER TABLE orders ADD COLUMN platform_fee_rate DOUBLE NULL', 'SELECT 1');
PREPARE report_statement FROM @report_ddl;
EXECUTE report_statement;
DEALLOCATE PREPARE report_statement;
-- Đơn cũ dùng mức phí 8% đang áp dụng trước khi có snapshot.
UPDATE orders SET platform_fee_rate = 0.08 WHERE platform_fee_rate IS NULL;
SET @report_ddl = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='orders' AND index_name='ix_orders_report_created')=0,
    'CREATE INDEX ix_orders_report_created ON orders(created_at)', 'SELECT 1');
PREPARE report_statement FROM @report_ddl;
EXECUTE report_statement;
DEALLOCATE PREPARE report_statement;
SET @report_ddl = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='orders' AND index_name='ix_orders_report_delivered')=0,
    'CREATE INDEX ix_orders_report_delivered ON orders(delivered_at)', 'SELECT 1');
PREPARE report_statement FROM @report_ddl;
EXECUTE report_statement;
DEALLOCATE PREPARE report_statement;
SET @report_ddl = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='refund' AND index_name='ix_refund_report_processed')=0,
    'CREATE INDEX ix_refund_report_processed ON refund(processed_at, status)', 'SELECT 1');
PREPARE report_statement FROM @report_ddl;
EXECUTE report_statement;
DEALLOCATE PREPARE report_statement;
