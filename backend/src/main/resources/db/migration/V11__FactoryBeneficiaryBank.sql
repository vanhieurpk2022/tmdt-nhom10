-- Bổ sung tên ngân hàng cho tài khoản thụ hưởng của xưởng, giữ nguyên tài khoản hiện có.
SET @add_factory_bank = IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = DATABASE() AND table_name = 'factory' AND column_name = 'bank_name') = 0,
    'ALTER TABLE factory ADD COLUMN bank_name VARCHAR(120) NULL', 'SELECT 1'
);
PREPARE factory_bank_statement FROM @add_factory_bank;
EXECUTE factory_bank_statement;
DEALLOCATE PREPARE factory_bank_statement;
