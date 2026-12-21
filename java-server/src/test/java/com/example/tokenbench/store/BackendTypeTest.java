package com.example.tokenbench.store;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BackendTypeTest {

    @Test
    void parsesWireValueAndUsesFallbackForBlank() {
        assertEquals(BackendType.MYSQL, BackendType.parse("mysql", BackendType.REDIS));
        assertEquals(BackendType.REDIS, BackendType.parse("", BackendType.REDIS));
        assertEquals("redis", BackendType.REDIS.wireValue());
    }

    @Test
    void rejectsUnknownBackend() {
        assertThrows(IllegalArgumentException.class, () -> BackendType.parse("mongo", BackendType.REDIS));
    }
}
