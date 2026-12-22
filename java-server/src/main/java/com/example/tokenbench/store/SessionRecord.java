package com.example.tokenbench.store;

/** MySQL 行和 Redis value 共用的会话记录模型。 */
public record SessionRecord(
        String sessionId,
        String tokenHash,
        long userId,
        String device,
        long issuedAt,
        long expiresAt,
        Long lastSeenAt,
        boolean revoked
) {
}
