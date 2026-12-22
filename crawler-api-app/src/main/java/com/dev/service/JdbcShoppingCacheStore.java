package com.dev.service;

import com.dev.shopping.ShoppingCacheStore;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** Lưu ở PostgreSQL thay vì Redis để bản demo vẫn có dữ liệu cũ khi trang bán hàng chậm hoặc chặn. */
@Component
@RequiredArgsConstructor
public class JdbcShoppingCacheStore implements ShoppingCacheStore {

    private final JdbcTemplate jdbc;

    @Override
    public Optional<Entry> get(String key) {
        return jdbc.query("SELECT payload, fetched_at FROM public.shopping_cache WHERE cache_key = ?",
                (rs, row) -> new Entry(rs.getString("payload"), rs.getTimestamp("fetched_at").toInstant()),
                key).stream().findFirst();
    }

    @Override
    public void put(String key, String payload) {
        jdbc.update("""
                INSERT INTO public.shopping_cache (cache_key, payload, fetched_at) VALUES (?, ?, now())
                ON CONFLICT (cache_key) DO UPDATE SET payload = EXCLUDED.payload, fetched_at = EXCLUDED.fetched_at
                """, key, payload);
    }
}
