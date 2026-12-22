package com.dev.shopping;

import java.time.Instant;
import java.util.Optional;

/** Nơi lưu tạm dữ liệu lấy từ các trang, còn nguyên sau khi khởi động lại app. */
public interface ShoppingCacheStore {

    record Entry(String payload, Instant fetchedAt) {
    }

    Optional<Entry> get(String key);

    void put(String key, String payload);
}
