package com.dev.shopping;

import com.dev.engine.ScrapeFailedException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Danh mục sản phẩm CellphoneS lấy từ sitemap công khai. robots.txt của họ không cho bot dùng trang tìm kiếm,
 * nên việc tìm diễn ra trên danh mục này. Sitemap nặng khoảng 90 MB nên chỉ tải lại mỗi tuần.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CellphonesCatalog {

    static final String SITE = "https://cellphones.com.vn/";
    private static final String INDEX = SITE + "sitemap/sitemap_index.xml";
    private static final String CACHE_KEY = "CELLPHONES:catalog";
    private static final Duration MAX_AGE = Duration.ofDays(7);
    private static final Duration FIRST_LOAD_WAIT = Duration.ofSeconds(25);
    private static final int PARALLEL_DOWNLOADS = 4;

    private static final Pattern LOC = Pattern.compile("<loc>\\s*https://cellphones\\.com\\.vn/([^<\\s]+)\\s*</loc>");

    private final ShoppingHttpClient http;
    private final ShoppingCacheStore cache;

    private volatile List<String> slugs = List.of();
    private volatile Instant loadedAt = Instant.EPOCH;
    private CompletableFuture<Void> refresh;

    /** Các đường dẫn dạng "iphone-15-256gb", không có đuôi .html. */
    public List<String> slugs() {
        if (slugs.isEmpty()) {
            Optional<ShoppingCacheStore.Entry> saved = cache.get(CACHE_KEY);
            saved.ifPresent(entry -> use(List.of(entry.payload().split("\n")), entry.fetchedAt()));
        }
        if (loadedAt.isBefore(Instant.now().minus(MAX_AGE))) {
            CompletableFuture<Void> running = startRefresh();
            if (slugs.isEmpty()) {
                waitForFirstLoad(running);
            }
        }
        return slugs;
    }

    private void waitForFirstLoad(CompletableFuture<Void> running) {
        try {
            running.get(FIRST_LOAD_WAIT.toSeconds(), TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new SourcePreparingException("Đang tải danh mục CellphoneS lần đầu, thử lại sau một phút");
        } catch (ExecutionException e) {
            throw new ScrapeFailedException("Không tải được danh mục CellphoneS", e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ScrapeFailedException("Bị ngắt khi tải danh mục CellphoneS", e);
        }
    }

    private synchronized CompletableFuture<Void> startRefresh() {
        if (refresh == null || refresh.isDone()) {
            refresh = CompletableFuture.runAsync(this::download);
            refresh.whenComplete((ok, error) -> {
                if (error != null) {
                    log.warn("Tải danh mục CellphoneS thất bại: {}", error.getMessage());
                }
            });
        }
        return refresh;
    }

    private void download() {
        List<String> files = locations(http.get(INDEX)).stream()
                .filter(path -> path.startsWith("sitemap/product-sitemap"))
                .toList();
        if (files.isEmpty()) {
            throw new ScrapeFailedException("Sitemap CellphoneS không có danh sách sản phẩm", null);
        }
        ExecutorService pool = Executors.newFixedThreadPool(PARALLEL_DOWNLOADS);
        try {
            List<Future<List<String>>> parts = files.stream()
                    .map(file -> pool.submit(() -> locations(http.get(SITE + file))))
                    .toList();
            List<String> all = new ArrayList<>();
            for (Future<List<String>> part : parts) {
                for (String path : part.get()) {
                    if (path.endsWith(".html") && path.indexOf('/') < 0) {
                        all.add(path.substring(0, path.length() - ".html".length()));
                    }
                }
            }
            List<String> distinct = all.stream().distinct().toList();
            cache.put(CACHE_KEY, String.join("\n", distinct));
            use(distinct, Instant.now());
            log.info("Đã tải danh mục CellphoneS: {} sản phẩm", distinct.size());
        } catch (ExecutionException e) {
            throw new ScrapeFailedException("Tải sitemap CellphoneS thất bại", e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ScrapeFailedException("Bị ngắt khi tải sitemap CellphoneS", e);
        } finally {
            pool.shutdownNow();
        }
    }

    private void use(List<String> newSlugs, Instant at) {
        slugs = newSlugs;
        loadedAt = at;
    }

    static List<String> locations(String xml) {
        List<String> result = new ArrayList<>();
        Matcher m = LOC.matcher(xml);
        while (m.find()) {
            result.add(m.group(1));
        }
        return result;
    }
}
