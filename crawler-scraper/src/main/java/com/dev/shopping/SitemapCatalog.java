package com.dev.shopping;

import com.dev.engine.ScrapeFailedException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Danh sách sản phẩm lấy từ sitemap, dùng cho các trang cấm trang tìm kiếm. Tải lại mỗi ngày. */
@Component
@RequiredArgsConstructor
class SitemapCatalog {

    private static final Duration REFRESH = Duration.ofDays(1);
    private static final Pattern LOC = Pattern.compile("<loc>\\s*(?:<!\\[CDATA\\[)?\\s*([^<\\s\\]]+)");

    private final ShoppingHttpClient http;
    private final ShoppingCacheStore cache;

    /** Trả về nhóm số 1 của mỗi địa chỉ khớp {@code product}. Tải lỗi thì dùng tạm danh sách cũ. */
    List<String> products(String key, String sitemapUrl, Pattern product) {
        ShoppingCacheStore.Entry saved = cache.get(key).orElse(null);
        if (saved != null && saved.fetchedAt().isAfter(Instant.now().minus(REFRESH))) {
            return saved.payload().lines().toList();
        }
        try {
            List<String> found = new ArrayList<>();
            Matcher loc = LOC.matcher(http.get(sitemapUrl));
            while (loc.find()) {
                Matcher m = product.matcher(loc.group(1));
                if (m.matches()) {
                    found.add(m.group(1));
                }
            }
            if (found.isEmpty()) {
                throw new ScrapeFailedException("Sitemap không có sản phẩm nào: " + sitemapUrl, null);
            }
            cache.put(key, String.join("\n", found));
            return found;
        } catch (ScrapeFailedException e) {
            if (saved != null) {
                return saved.payload().lines().toList();
            }
            throw e;
        }
    }
}
