package com.dev.shopping;

import com.dev.engine.ScrapeFailedException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Danh sách sản phẩm lấy từ sitemap, dùng cho các trang cấm trang tìm kiếm. Tải lại mỗi ngày. */
@Component
@RequiredArgsConstructor
class SitemapCatalog {

    private static final Duration REFRESH = Duration.ofDays(1);
    private static final int PARALLEL = 4;
    private static final Pattern LOC = Pattern.compile("<loc>\\s*(?:<!\\[CDATA\\[)?\\s*([^<\\s\\]]+)");

    private final ShoppingHttpClient http;
    private final ShoppingCacheStore cache;

    List<String> products(String key, String sitemapUrl, Pattern product) {
        return products(key, List.of(sitemapUrl), null, product);
    }

    /**
     * Trả về nhóm số 1 của mỗi địa chỉ khớp {@code product}. Tải lỗi thì dùng tạm danh sách cũ.
     *
     * @param parts sitemap con cần tải khi {@code sitemapUrls} là mục lục; null nếu không có mục lục
     */
    List<String> products(String key, List<String> sitemapUrls, Pattern parts, Pattern product) {
        ShoppingCacheStore.Entry saved = cache.get(key).orElse(null);
        if (saved != null && saved.fetchedAt().isAfter(Instant.now().minus(REFRESH))) {
            return saved.payload().lines().toList();
        }
        try {
            List<String> urls = sitemapUrls;
            if (parts != null) {
                urls = PageLoader.load(sitemapUrls, PARALLEL, url -> locations(http.get(url))).stream()
                        .flatMap(List::stream).filter(url -> parts.matcher(url).matches()).toList();
            }
            AtomicReference<ScrapeFailedException> failure = new AtomicReference<>();
            Set<String> found = new LinkedHashSet<>();
            PageLoader.load(urls, PARALLEL, url -> {
                try {
                    return locations(http.get(url));
                } catch (ScrapeFailedException e) {
                    failure.set(e);
                    throw e;
                }
            }).forEach(locations -> locations.forEach(location -> {
                Matcher m = product.matcher(location);
                if (m.matches()) {
                    found.add(m.group(1));
                }
            }));
            if (found.isEmpty()) {
                throw new ScrapeFailedException("Sitemap không có sản phẩm nào: " + sitemapUrls.get(0), null);
            }
            if (failure.get() != null) {
                // Thiếu một phần thì không lưu, để lần sau tải lại cho đủ
                return saved != null ? saved.payload().lines().toList() : List.copyOf(found);
            }
            cache.put(key, String.join("\n", found));
            return List.copyOf(found);
        } catch (ScrapeFailedException e) {
            if (saved != null) {
                return saved.payload().lines().toList();
            }
            throw e;
        }
    }

    private static List<String> locations(String xml) {
        List<String> urls = new ArrayList<>();
        Matcher m = LOC.matcher(xml);
        while (m.find()) {
            urls.add(m.group(1));
        }
        return urls;
    }
}
