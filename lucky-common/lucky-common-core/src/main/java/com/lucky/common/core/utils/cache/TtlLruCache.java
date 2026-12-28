package com.lucky.common.core.utils.cache;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * 带过期时间与 LRU 淘汰的本地缓存
 * <p>
 * 原先本地缓存「满了直接 clear」，命中率会突然掉到零；且没有过期时间，
 * 多实例广播丢失时旧配置会一直留在节点上。这里改为按访问顺序淘汰最久未用的条目，
 * 并为每条记录设置统一 TTL 兜底。
 * <p>
 * 读写都在锁内完成，锁内只做内存操作；加载逻辑放在锁外执行，
 * 首次并发未命中可能重复加载，由调用方决定是否可接受。
 *
 * @author lucky
 */
public final class TtlLruCache<K, V> {

    private final int maxSize;

    private final long ttlMillis;

    private final LongSupplier clock;

    /**
     * 按访问顺序维护的条目表：头部是最久未使用的条目
     */
    private final LinkedHashMap<K, Entry<V>> entries = new LinkedHashMap<>(16, 0.75f, true);

    public TtlLruCache(int maxSize, long ttlMillis) {
        this(maxSize, ttlMillis, System::currentTimeMillis);
    }

    public TtlLruCache(int maxSize, long ttlMillis, LongSupplier clock) {
        this.maxSize = Math.max(1, maxSize);
        this.ttlMillis = Math.max(0L, ttlMillis);
        this.clock = clock == null ? System::currentTimeMillis : clock;
    }

    /**
     * 读取未过期的缓存值，不存在或已过期返回 null
     */
    public synchronized V get(K key) {
        Entry<V> entry = entries.get(key);
        if (entry == null) {
            return null;
        }
        if (isExpired(entry)) {
            entries.remove(key);
            return null;
        }
        return entry.value();
    }

    /**
     * 读取缓存，缺失或已过期时通过 loader 回源并写入
     */
    public V getOrLoad(K key, Supplier<V> loader) {
        V cached = get(key);
        if (cached != null) {
            return cached;
        }
        V loaded = loader.get();
        if (loaded != null) {
            put(key, loaded);
        }
        return loaded;
    }

    /**
     * 写入缓存，超过容量时淘汰最久未使用的条目
     */
    public synchronized void put(K key, V value) {
        if (value == null) {
            entries.remove(key);
            return;
        }
        purgeExpired();
        entries.put(key, new Entry<>(value, clock.getAsLong() + ttlMillis));
        Iterator<Map.Entry<K, Entry<V>>> iterator = entries.entrySet().iterator();
        while (entries.size() > maxSize && iterator.hasNext()) {
            iterator.next();
            iterator.remove();
        }
    }

    /**
     * 清除单个键
     */
    public synchronized void invalidate(K key) {
        entries.remove(key);
    }

    /**
     * 按条件批量清除键，用于按前缀失效单个智能体等场景
     */
    public synchronized void invalidateIf(Predicate<K> predicate) {
        entries.keySet().removeIf(predicate);
    }

    /**
     * 清空全部条目
     */
    public synchronized void clear() {
        entries.clear();
    }

    /**
     * 当前缓存条目数（含尚未清理的过期条目）
     */
    public synchronized int size() {
        return entries.size();
    }

    private boolean isExpired(Entry<V> entry) {
        return clock.getAsLong() >= entry.expireAt();
    }

    private void purgeExpired() {
        long now = clock.getAsLong();
        entries.values().removeIf(entry -> now >= entry.expireAt());
    }

    /**
     * 缓存条目
     */
    private record Entry<V>(V value, long expireAt) {
    }

}
