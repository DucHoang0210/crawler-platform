package com.dev.service;

import com.dev.cache.RedisFallback;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
@Slf4j
public class RateLimitService {

    private final StringRedisTemplate redisTemplate;
    private final RedisFallback fallback;

    /** Đếm trong bộ nhớ khi Redis tắt, để vẫn giới hạn được thay vì báo lỗi. */
    private final Map<String, Window> local = new ConcurrentHashMap<>();

    private record Window(long count, long endsAt) {
    }

    public boolean allow(String key, long maxRequests, Duration window) {
        Long count = fallback.call(() -> countInRedis(key, window), () -> countInMemory(key, window));
        boolean allowed = count != null && count <= maxRequests;
        log.info("[RATE LIMIT] key={} | count={} | max={} | allowed={}", key, count, maxRequests, allowed);
        return allowed;
    }

    private Long countInRedis(String key, Duration window) {
        Long count = redisTemplate.opsForValue().increment(key);
        if (count != null && count == 1) {
            redisTemplate.expire(key, window);
        }
        return count;
    }

    private Long countInMemory(String key, Duration window) {
        long now = System.currentTimeMillis();
        local.values().removeIf(w -> w.endsAt() <= now);
        return local.compute(key, (k, w) -> w == null || w.endsAt() <= now
                ? new Window(1, now + window.toMillis()) : new Window(w.count() + 1, w.endsAt())).count();
    }
}
