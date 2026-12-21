package com.example.tokenbench.store;

import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;

/** 把请求中的 backend 映射到对应存储实现，避免通过重启服务切换后端。 */
@Component
public class TokenStoreRouter {

    private final Map<BackendType, TokenStore> stores;

    public TokenStoreRouter(MysqlTokenStore mysqlTokenStore, RedisTokenStore redisTokenStore) {
        EnumMap<BackendType, TokenStore> map = new EnumMap<>(BackendType.class);
        map.put(BackendType.MYSQL, mysqlTokenStore);
        map.put(BackendType.REDIS, redisTokenStore);
        this.stores = Map.copyOf(map);
    }

    public TokenStore forBackend(BackendType backend) {
        TokenStore store = stores.get(backend);
        if (store == null) {
            throw new IllegalArgumentException("未配置存储后端: " + backend);
        }
        return store;
    }
}
