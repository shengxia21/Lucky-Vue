package com.lucky.common.core.utils.cache;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 带过期时间与 LRU 淘汰的本地缓存
 *
 * @author lucky
 */
class TtlLruCacheTest {

    @Test
    @DisplayName("容量超限时淘汰最久未使用的条目，而不是一次性清空")
    void evictsLeastRecentlyUsedEntryWhenFull() {
        TtlLruCache<String, Integer> cache = new TtlLruCache<>(2, 60_000L);
        cache.put("a", 1);
        cache.put("b", 2);
        // 访问 a 后 b 成为最久未使用
        assertThat(cache.get("a")).isEqualTo(1);
        cache.put("c", 3);

        assertThat(cache.size()).isEqualTo(2);
        assertThat(cache.get("b")).isNull();
        assertThat(cache.get("a")).isEqualTo(1);
        assertThat(cache.get("c")).isEqualTo(3);
    }

    @Test
    @DisplayName("条目过期后读取返回空，getOrLoad 重新回源")
    void entryExpiresAfterTtl() {
        AtomicLong clock = new AtomicLong(1_000L);
        TtlLruCache<String, String> cache = new TtlLruCache<>(10, 500L, clock::get);
        AtomicInteger loads = new AtomicInteger();
        assertThat(cache.getOrLoad("k", () -> "v" + loads.incrementAndGet())).isEqualTo("v1");

        clock.addAndGet(499L);
        assertThat(cache.get("k")).isEqualTo("v1");

        clock.addAndGet(2L);
        assertThat(cache.get("k")).isNull();
        assertThat(cache.getOrLoad("k", () -> "v" + loads.incrementAndGet())).isEqualTo("v2");
    }

    @Test
    @DisplayName("loader 返回空时不写入缓存，下次仍会回源")
    void doesNotCacheNullLoadResult() {
        TtlLruCache<String, String> cache = new TtlLruCache<>(10, 60_000L);
        AtomicInteger loads = new AtomicInteger();

        assertThat(cache.getOrLoad("k", () -> {
            loads.incrementAndGet();
            return null;
        })).isNull();
        cache.getOrLoad("k", () -> {
            loads.incrementAndGet();
            return null;
        });

        assertThat(loads).hasValue(2);
        assertThat(cache.size()).isZero();
    }

    @Test
    @DisplayName("按条件批量清除：按前缀失效单个实体的缓存")
    void invalidatesKeysByPredicate() {
        TtlLruCache<String, Integer> cache = new TtlLruCache<>(10, 60_000L);
        cache.put("7:a", 1);
        cache.put("7:b", 2);
        cache.put("8:a", 3);

        cache.invalidateIf(key -> key.startsWith("7:"));

        assertThat(cache.get("7:a")).isNull();
        assertThat(cache.get("7:b")).isNull();
        assertThat(cache.get("8:a")).isEqualTo(3);
    }

}
