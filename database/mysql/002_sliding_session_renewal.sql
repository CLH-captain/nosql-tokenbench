-- TokenBench sliding session renewal migration.
-- This migration is additive and idempotent; it never drops or truncates data.
USE nosql_token_bench;

SET @ddl = IF(
    (SELECT COUNT(*) FROM information_schema.COLUMNS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tb_benchmark_result'
        AND COLUMN_NAME = 'renewal_requests') = 0,
    'ALTER TABLE tb_benchmark_result ADD COLUMN renewal_requests INT NOT NULL DEFAULT 0',
    'SELECT 1');
PREPARE ntb_stmt FROM @ddl;
EXECUTE ntb_stmt;
DEALLOCATE PREPARE ntb_stmt;

SET @ddl = IF(
    (SELECT COUNT(*) FROM information_schema.COLUMNS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tb_benchmark_result'
        AND COLUMN_NAME = 'renewal_success_requests') = 0,
    'ALTER TABLE tb_benchmark_result ADD COLUMN renewal_success_requests INT NOT NULL DEFAULT 0',
    'SELECT 1');
PREPARE ntb_stmt FROM @ddl;
EXECUTE ntb_stmt;
DEALLOCATE PREPARE ntb_stmt;

SET @ddl = IF(
    (SELECT COUNT(*) FROM information_schema.COLUMNS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tb_benchmark_result'
        AND COLUMN_NAME = 'renewal_failed_requests') = 0,
    'ALTER TABLE tb_benchmark_result ADD COLUMN renewal_failed_requests INT NOT NULL DEFAULT 0',
    'SELECT 1');
PREPARE ntb_stmt FROM @ddl;
EXECUTE ntb_stmt;
DEALLOCATE PREPARE ntb_stmt;

SET @ddl = IF(
    (SELECT COUNT(*) FROM information_schema.COLUMNS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tb_benchmark_result'
        AND COLUMN_NAME = 'renewal_rate') = 0,
    'ALTER TABLE tb_benchmark_result ADD COLUMN renewal_rate DECIMAL(10,6) NOT NULL DEFAULT 0',
    'SELECT 1');
PREPARE ntb_stmt FROM @ddl;
EXECUTE ntb_stmt;
DEALLOCATE PREPARE ntb_stmt;

SET @ddl = IF(
    (SELECT COUNT(*) FROM information_schema.COLUMNS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tb_benchmark_result'
        AND COLUMN_NAME = 'renewal_p99_ms') = 0,
    'ALTER TABLE tb_benchmark_result ADD COLUMN renewal_p99_ms DECIMAL(14,3) NOT NULL DEFAULT 0',
    'SELECT 1');
PREPARE ntb_stmt FROM @ddl;
EXECUTE ntb_stmt;
DEALLOCATE PREPARE ntb_stmt;
