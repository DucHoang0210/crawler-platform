package com.dev.service;

import com.dev.cache.RedisFallback;
import com.dev.shopping.ShoppingCacheStore;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Đọc kết quả tìm kiếm từ Redis trước, không có thì đọc PostgreSQL. PostgreSQL vẫn giữ bản đầy đủ,
 * nên tắt Redis chỉ làm chậm hơn chứ không mất dữ liệu.
 */
@Primary
@Component
@RequiredArgsConstructor
public class RedisShoppingCacheStore implements ShoppingCacheStore {

    /** Chỉ kết quả tìm kiếm mới vào Redis; danh mục của các trang nặng vài MB và đọc thưa. */
    private static final String SEARCH_PREFIX = "search|";

    private final JdbcShoppingCacheStore database;
    private final StringRedisTemplate redis;
    private final RedisFallback fallback;

    @Value("${crawler.redis.key-prefix:crawler:local}")
    private String keyPrefix = "crawler:local";

    @Override
    public Optional<Entry> get(String key) {
        if (!key.startsWith(SEARCH_PREFIX)) {
            return database.get(key);
        }
        Entry cached = decode(fallback.call(() -> redis.opsForValue().get(redisKey(key)), () -> null));
        if (cached != null) {
            return Optional.of(cached);
        }
        Optional<Entry> saved = database.get(key);
        saved.ifPresent(entry -> remember(key, entry));
        return saved;
    }

    @Override
    public void put(String key, String payload) {
        database.put(key, payload);
        if (key.startsWith(SEARCH_PREFIX)) {
            remember(key, new Entry(payload, Instant.now()));
        }
    }

    /** Chỉ giữ trong lúc kết quả còn mới; kết quả cũ đằng nào cũng phải hỏi lại trang bán hàng. */
    private void remember(String key, Entry entry) {
        Duration left = Duration.between(Instant.now(), entry.fetchedAt().plus(ShoppingSearchService.FRESH));
        if (left.toMillis() > 0) {
            fallback.call(() -> {
                redis.opsForValue().set(redisKey(key), entry.fetchedAt().toEpochMilli() + "\n" + entry.payload(), left);
                return null;
            }, () -> null);
        }
    }

    private String redisKey(String key) {
        return keyPrefix + ":shopping:" + key;
    }

    private static Entry decode(String value) {
        int split = value == null ? -1 : value.indexOf('\n');
        return split < 0 ? null
                : new Entry(value.substring(split + 1), Instant.ofEpochMilli(Long.parseLong(value.substring(0, split))));
    }
}
