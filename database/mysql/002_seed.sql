-- Repeatable demo seed. Benchmark data is generated through HTTP by tools/seed_data.py.
USE nosql_token_bench;

INSERT INTO tb_user_account (user_id, username, email, status)
VALUES
    (10001, 'demo_user_0001', 'demo_user_0001@example.test', 'ACTIVE'),
    (10002, 'demo_user_0002', 'demo_user_0002@example.test', 'ACTIVE'),
    (10003, 'demo_user_0003', 'demo_user_0003@example.test', 'ACTIVE'),
    (10004, 'demo_user_0004', 'demo_user_0004@example.test', 'ACTIVE'),
    (10005, 'demo_user_0005', 'demo_user_0005@example.test', 'ACTIVE'),
    (10006, 'demo_user_0006', 'demo_user_0006@example.test', 'ACTIVE'),
    (10007, 'demo_user_0007', 'demo_user_0007@example.test', 'ACTIVE'),
    (10008, 'demo_user_0008', 'demo_user_0008@example.test', 'ACTIVE'),
    (10009, 'demo_user_0009', 'demo_user_0009@example.test', 'ACTIVE'),
    (10010, 'demo_user_0010', 'demo_user_0010@example.test', 'ACTIVE'),
    (10011, 'demo_user_0011', 'demo_user_0011@example.test', 'ACTIVE'),
    (10012, 'demo_user_0012', 'demo_user_0012@example.test', 'ACTIVE'),
    (10013, 'demo_user_0013', 'demo_user_0013@example.test', 'ACTIVE'),
    (10014, 'demo_user_0014', 'demo_user_0014@example.test', 'ACTIVE'),
    (10015, 'demo_user_0015', 'demo_user_0015@example.test', 'ACTIVE'),
    (10016, 'demo_user_0016', 'demo_user_0016@example.test', 'ACTIVE'),
    (10017, 'demo_user_0017', 'demo_user_0017@example.test', 'ACTIVE'),
    (10018, 'demo_user_0018', 'demo_user_0018@example.test', 'ACTIVE'),
    (10019, 'demo_user_0019', 'demo_user_0019@example.test', 'ACTIVE'),
    (10020, 'demo_user_0020', 'demo_user_0020@example.test', 'ACTIVE')
ON DUPLICATE KEY UPDATE
    email = VALUES(email), status = VALUES(status), updated_at = CURRENT_TIMESTAMP(3);
