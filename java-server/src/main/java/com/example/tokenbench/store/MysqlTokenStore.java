package com.example.tokenbench.store;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

/** MySQL 会话存储，使用 v2.1 的 tb_login_session 表。 */
@Repository
public class MysqlTokenStore implements TokenStore {

    private final JdbcTemplate jdbc;

    public MysqlTokenStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void save(SessionRecord session) {
        jdbc.update(
                "INSERT INTO tb_login_session " +
                        "(session_id, token_hash, user_id, device, issued_at, expires_at, revoked_at, last_seen_at) " +
                        "VALUES (?, ?, ?, ?, ?, ?, NULL, NULL) " +
                        "ON DUPLICATE KEY UPDATE user_id = VALUES(user_id), device = VALUES(device), " +
                        "issued_at = VALUES(issued_at), expires_at = VALUES(expires_at), " +
                        "revoked_at = NULL, last_seen_at = NULL",
                session.sessionId(),
                session.tokenHash(),
                session.userId(),
                session.device(),
                new Timestamp(session.issuedAt()),
                new Timestamp(session.expiresAt()));
    }

    @Override
    public Optional<SessionRecord> findByTokenHash(String tokenHash) {
        List<SessionRecord> rows = jdbc.query(
                "SELECT session_id, token_hash, user_id, device, issued_at, expires_at, revoked_at, last_seen_at " +
                        "FROM tb_login_session WHERE token_hash = ? LIMIT 1",
                (rs, rowNum) -> new SessionRecord(
                        rs.getString("session_id"),
                        rs.getString("token_hash"),
                        rs.getLong("user_id"),
                        rs.getString("device"),
                        rs.getTimestamp("issued_at").getTime(),
                        rs.getTimestamp("expires_at").getTime(),
                        rs.getTimestamp("last_seen_at") == null ? null : rs.getTimestamp("last_seen_at").getTime(),
                        rs.getTimestamp("revoked_at") != null
                ),
                tokenHash);
        return rows.stream().findFirst();
    }

    @Override
    public boolean renew(SessionRecord session, long newExpiresAt, long lastSeenAt) {
        int updated = jdbc.update(
                "UPDATE tb_login_session SET expires_at = ?, last_seen_at = ? " +
                        "WHERE token_hash = ? AND revoked_at IS NULL " +
                        "AND expires_at > CURRENT_TIMESTAMP(3)",
                new Timestamp(newExpiresAt),
                new Timestamp(lastSeenAt),
                session.tokenHash());
        return updated == 1;
    }

    @Override
    public void revoke(String tokenHash) {
        jdbc.update(
                "UPDATE tb_login_session SET revoked_at = CURRENT_TIMESTAMP(3), " +
                        "last_seen_at = CURRENT_TIMESTAMP(3) WHERE token_hash = ?",
                tokenHash);
    }

    @Override
    public String backend() {
        return BackendType.MYSQL.wireValue();
    }
}
