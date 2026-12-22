-- TokenBench v2.1 canonical MySQL schema.
-- This script is idempotent and does not drop existing tables.
CREATE DATABASE IF NOT EXISTS nosql_token_bench
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_general_ci;

USE nosql_token_bench;

CREATE TABLE IF NOT EXISTS tb_user_account (
    user_id     BIGINT       NOT NULL,
    username    VARCHAR(64)  NOT NULL,
    email       VARCHAR(128) NOT NULL,
    status      VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (user_id),
    UNIQUE KEY uk_tb_user_username (username),
    UNIQUE KEY uk_tb_user_email (email),
    KEY idx_tb_user_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='TokenBench demo users';

CREATE TABLE IF NOT EXISTS tb_login_session (
    session_id   CHAR(36)     NOT NULL,
    token_hash   CHAR(64)     NOT NULL,
    user_id      BIGINT       NOT NULL,
    device       VARCHAR(64)  NOT NULL,
    issued_at    DATETIME(3)  NOT NULL,
    expires_at   DATETIME(3)  NOT NULL,
    revoked_at   DATETIME(3)  NULL,
    last_seen_at DATETIME(3)  NULL,
    PRIMARY KEY (session_id),
    UNIQUE KEY uk_tb_session_token_hash (token_hash),
    KEY idx_tb_session_user_expire (user_id, expires_at),
    KEY idx_tb_session_expire (expires_at),
    CONSTRAINT fk_tb_session_user FOREIGN KEY (user_id) REFERENCES tb_user_account (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Login sessions for MySQL comparison';

CREATE TABLE IF NOT EXISTS tb_verification_code (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    user_id     BIGINT       NOT NULL,
    scene       VARCHAR(32)  NOT NULL,
    code_hash   CHAR(64)     NOT NULL,
    expires_at  DATETIME(3)  NOT NULL,
    used_at     DATETIME(3)  NULL,
    created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_tb_verify_user_scene (user_id, scene, expires_at),
    CONSTRAINT fk_tb_verify_user FOREIGN KEY (user_id) REFERENCES tb_user_account (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Verification codes';

CREATE TABLE IF NOT EXISTS tb_rate_limit_event (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    subject_key   VARCHAR(128) NOT NULL,
    route         VARCHAR(128) NOT NULL,
    window_start  DATETIME(3)  NOT NULL,
    request_count INT          NOT NULL DEFAULT 0,
    blocked_count INT          NOT NULL DEFAULT 0,
    created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_tb_rate_window (subject_key, route, window_start),
    KEY idx_tb_rate_route_time (route, window_start)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Fixed-window rate limit records';

CREATE TABLE IF NOT EXISTS tb_login_audit (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    request_id  VARCHAR(64)  NOT NULL,
    user_id     BIGINT       NULL,
    backend     VARCHAR(16)  NOT NULL,
    action      VARCHAR(32)  NOT NULL,
    result      VARCHAR(16)  NOT NULL,
    detail_json JSON         NULL,
    created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_tb_audit_request (request_id),
    KEY idx_tb_audit_user_time (user_id, created_at),
    KEY idx_tb_audit_backend_action (backend, action, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Business audit records';

CREATE TABLE IF NOT EXISTS tb_benchmark_run (
    run_id        VARCHAR(32)  NOT NULL,
    status        VARCHAR(16)  NOT NULL,
    config_json   JSON         NOT NULL,
    output_dir    VARCHAR(512) NOT NULL,
    started_at    DATETIME(3)  NULL,
    finished_at   DATETIME(3)  NULL,
    error_message VARCHAR(2000) NULL,
    created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (run_id),
    KEY idx_tb_bench_run_status_time (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Benchmark run metadata';

CREATE TABLE IF NOT EXISTS tb_benchmark_result (
    id                 BIGINT        NOT NULL AUTO_INCREMENT,
    run_id             VARCHAR(32)   NOT NULL,
    backend            VARCHAR(16)   NOT NULL,
    operation          VARCHAR(16)   NOT NULL,
    concurrency        INT           NOT NULL,
    repeat_index       INT           NOT NULL,
    phase              VARCHAR(16)   NOT NULL,
    total_requests     INT           NOT NULL,
    success_requests   INT           NOT NULL,
    duration_ms        DECIMAL(14,3) NOT NULL,
    qps                DECIMAL(14,3) NOT NULL,
    avg_ms             DECIMAL(14,3) NOT NULL,
    min_ms             DECIMAL(14,3) NOT NULL,
    p50_ms             DECIMAL(14,3) NOT NULL,
    p95_ms             DECIMAL(14,3) NOT NULL,
    p99_ms             DECIMAL(14,3) NOT NULL,
    max_ms             DECIMAL(14,3) NOT NULL,
    errors             INT           NOT NULL DEFAULT 0,
    error_rate         DECIMAL(10,6) NOT NULL DEFAULT 0,
    token_pool_size    INT           NOT NULL DEFAULT 0,
    renewal_requests   INT           NOT NULL DEFAULT 0,
    renewal_success_requests INT    NOT NULL DEFAULT 0,
    renewal_failed_requests  INT    NOT NULL DEFAULT 0,
    renewal_rate       DECIMAL(10,6) NOT NULL DEFAULT 0,
    renewal_p99_ms     DECIMAL(14,3) NOT NULL DEFAULT 0,
    created_at         DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_tb_result_run (run_id, phase, backend, operation, concurrency),
    KEY idx_tb_result_summary (backend, operation, concurrency, phase),
    CONSTRAINT fk_tb_result_run FOREIGN KEY (run_id) REFERENCES tb_benchmark_run (run_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Benchmark raw and summary indexes';
