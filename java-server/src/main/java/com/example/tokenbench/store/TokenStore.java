package com.example.tokenbench.store;

import java.util.Optional;

/**
 * 存储抽象：把"读/写 token"这件事抽象出来。
 * Java 侧业务代码只依赖这个接口，不关心底层是 MySQL 还是 Redis。
 * 这样切换后端时，Controller/Service 一行都不用改——这正是本实验控制变量的关键。
 */
public interface TokenStore {

    /** 写入会话。时间戳统一使用毫秒，便于两个后端保持相同口径。 */
    void save(SessionRecord session);

    /** 按 token hash 读取会话，过期和撤销由 TokenService 统一判断。 */
    Optional<SessionRecord> findByTokenHash(String tokenHash);

    /** 条件续期：存储层只负责写入并返回是否仍然更新到了有效会话。 */
    boolean renew(SessionRecord session, long newExpiresAt, long lastSeenAt);

    /** 撤销会话。Redis 删除 key，MySQL 写 revoked_at。 */
    void revoke(String tokenHash);

    /** 返回后端标识，便于压测脚本打标签 */
    String backend();
}
