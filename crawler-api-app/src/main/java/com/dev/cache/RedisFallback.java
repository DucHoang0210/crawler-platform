package com.dev.cache;

import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.function.Supplier;

/** Redis chỉ giúp chạy nhanh hơn. Khi Redis tắt thì dùng cách dự phòng, và tạm nghỉ gọi để không phải chờ kết nối mỗi lần. */
@Slf4j
@Component
public class RedisFallback {

    private static final long PAUSE_NANOS = Duration.ofSeconds(30).toNanos();

    private volatile Long pausedAt;

    public <T> T call(Supplier<T> redis, Supplier<T> fallback) {
        Long since = pausedAt;
        if (since != null && System.nanoTime() - since < PAUSE_NANOS) {
            return fallback.get();
        }
        T result;
        try {
            result = redis.get();
            pausedAt = null;
        } catch (DataAccessException e) {
            pausedAt = System.nanoTime();
            log.warn("Redis không dùng được, chuyển sang dự phòng trong 30 giây: {}", e.getMessage());
            return fallback.get();
        }
        return result;
    }
}
