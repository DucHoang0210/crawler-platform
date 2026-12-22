package com.dev.shopping;

import com.dev.engine.ScrapeFailedException;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;

/** Mở nhiều trang sản phẩm cùng lúc. Vài trang lỗi thì bỏ qua, lỗi hết mới coi là trang bán hàng đang hỏng. */
@Slf4j
final class PageLoader {

    private PageLoader() {
    }

    static <T> List<T> load(List<String> urls, int parallel, Function<String, T> reader) {
        if (urls.isEmpty()) {
            return List.of();
        }
        ExecutorService pool = Executors.newFixedThreadPool(parallel);
        try {
            List<Future<T>> running = urls.stream().map(url -> pool.submit(() -> reader.apply(url))).toList();
            List<T> pages = new ArrayList<>();
            Throwable lastError = null;
            for (int i = 0; i < running.size(); i++) {
                try {
                    pages.add(running.get(i).get());
                } catch (ExecutionException e) {
                    lastError = e.getCause();
                    log.warn("Không đọc được {}: {}", urls.get(i), lastError.getMessage());
                }
            }
            if (pages.isEmpty()) {
                throw new ScrapeFailedException(lastError.getMessage(), lastError);
            }
            return pages;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ScrapeFailedException("Bị ngắt khi đọc trang sản phẩm", e);
        } finally {
            pool.shutdownNow();
        }
    }
}
