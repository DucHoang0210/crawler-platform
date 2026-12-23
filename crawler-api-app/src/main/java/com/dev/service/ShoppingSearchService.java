package com.dev.service;

import com.dev.shopping.ItemCondition;
import com.dev.shopping.Offer;
import com.dev.shopping.OfferComparer;
import com.dev.shopping.OfferGroup;
import com.dev.shopping.ProductSpec;
import com.dev.shopping.ShoppingCacheStore;
import com.dev.shopping.ShoppingSource;
import com.dev.shopping.SourcePreparingException;
import com.dev.shopping.SourceResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.text.Collator;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Tìm một sản phẩm trên mọi trang hỗ trợ và so sánh các nơi bán. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ShoppingSearchService {

    static final Duration FRESH = Duration.ofMinutes(30);
    /** Đổi số này khi thay cách ghép sản phẩm, để không dùng lại kết quả ghép theo cách cũ. */
    private static final String CACHE_VERSION = "v3";
    /** Mỗi trang một luồng: pool mặc định của Java ít luồng hơn số trang nên có trang phải xếp hàng chờ. */
    private static final ExecutorService SEARCHERS = Executors.newCachedThreadPool(task -> {
        Thread thread = new Thread(task, "shopping-search");
        thread.setDaemon(true);
        return thread;
    });
    private static final int MAX_QUERY_LENGTH = 150;

    private final List<ShoppingSource> sources;
    private final ShoppingCacheStore cache;
    private final ObjectMapper mapper;

    public enum SourceStatus {
        /** Vừa lấy từ trang. */
        LIVE,
        /** Lấy trong vòng 30 phút. */
        CACHED,
        /** Trang đang lỗi nên dùng kết quả cũ. */
        STALE,
        /** Đang tải danh mục lần đầu. */
        PREPARING,
        ERROR
    }

    public record SourceReport(String source, String name, SourceStatus status, int offerCount, int unavailable,
                               Instant fetchedAt, String message) {
    }

    /** App hiểu câu tìm kiếm thế nào, để người mua sửa lại khi hiểu sai. */
    public record Understood(String product, Integer storageGb, Integer ramGb, String cpu, String gpu, ItemCondition condition) {
    }

    /** @param unconfirmed đúng dòng máy nhưng trang không ghi rõ phiên bản, không đưa vào so sánh giá */
    public record ShoppingSearchResponse(String query, Understood understood, List<OfferGroup> groups,
                                         List<Offer> unconfirmed, List<SourceReport> sources) {
    }

    private record Outcome(SourceReport report, List<Offer> offers) {
    }

    /** Vì sao không tìm được theo câu này, null nếu tìm được. */
    public static String problem(String text) {
        if (text == null || text.isBlank()) {
            return "Hãy nhập tên sản phẩm muốn mua";
        }
        if (text.length() > MAX_QUERY_LENGTH) {
            return "Tên sản phẩm dài quá " + MAX_QUERY_LENGTH + " ký tự";
        }
        ProductSpec query = ProductSpec.parse(text);
        if (query.accessory()) {
            return "Hiện chỉ hỗ trợ điện thoại và laptop, chưa có phụ kiện và thiết bị khác";
        }
        if (!query.specificEnough()) {
            return "Hãy nhập rõ dòng máy, ví dụ \"iPhone 15 128GB\" hoặc \"MacBook Air M4\"";
        }
        return null;
    }

    public ShoppingSearchResponse search(String text, ItemCondition condition) {
        return search(text, condition, FRESH);
    }

    /** @param condition null thì đọc từ câu tìm kiếm ("iphone 15 cũ"), không ghi gì là máy mới
     *  @param maxAge kết quả đã lưu cũ hơn mức này thì hỏi lại trang */
    public ShoppingSearchResponse search(String text, ItemCondition condition, Duration maxAge) {
        String problem = problem(text);
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
        ProductSpec query = ProductSpec.parse(text);
        ItemCondition wanted = condition != null ? condition : query.condition();

        List<CompletableFuture<Outcome>> running = sources.stream()
                .map(source -> CompletableFuture.supplyAsync(() -> searchOne(source, query, wanted, maxAge), SEARCHERS))
                .toList();
        List<Outcome> outcomes = running.stream().map(CompletableFuture::join).toList();

        List<Offer> offers = outcomes.stream().flatMap(o -> o.offers().stream()).toList();
        return new ShoppingSearchResponse(
                text.trim(),
                new Understood(query.searchText(), query.storageGb(), query.ramGb(), query.cpu(), query.gpu(), wanted),
                OfferComparer.compare(offers.stream().filter(Offer::versionConfirmed).toList()),
                offers.stream().filter(o -> !o.versionConfirmed()).toList(),
                outcomes.stream().map(Outcome::report).toList());
    }

    /** Danh sách trang dùng chung cho mục Mua hàng, Quét URL và Cài đặt. */
    public List<Shop> shops() {
        Collator vietnamese = Collator.getInstance(Locale.forLanguageTag("vi-VN"));
        return sources.stream().map(s -> new Shop(s.code(), s.displayName(), s.domain()))
                .sorted((a, b) -> vietnamese.compare(a.name(), b.name())).toList();
    }

    public record Shop(String code, String name, String domain) {
    }

    private Outcome searchOne(ShoppingSource source, ProductSpec query, ItemCondition condition, Duration maxAge) {
        String key = String.join("|", "search", CACHE_VERSION, source.code(), condition.name(), query.type().name(),
                String.valueOf(query.brand()), String.join(" ", query.modelTokens()), String.valueOf(query.storageGb()),
                String.valueOf(query.ramGb()), String.valueOf(query.cpu()), String.valueOf(query.gpu()), String.valueOf(query.fiveG()));
        Optional<ShoppingCacheStore.Entry> saved = cache.get(key);
        if (saved.isPresent() && saved.get().fetchedAt().isAfter(Instant.now().minus(maxAge))) {
            SourceResult result = read(saved.get().payload());
            if (result != null) {
                return outcome(source, SourceStatus.CACHED, result, saved.get().fetchedAt(), null);
            }
        }
        try {
            SourceResult result = source.search(query, condition);
            cache.put(key, mapper.writeValueAsString(result));
            return outcome(source, SourceStatus.LIVE, result, Instant.now(), null);
        } catch (SourcePreparingException e) {
            return failed(source, SourceStatus.PREPARING, e.getMessage());
        } catch (RuntimeException | JsonProcessingException e) {
            log.warn("Tìm trên {} thất bại: {}", source.code(), e.getMessage());
            SourceResult old = saved.map(entry -> read(entry.payload())).orElse(null);
            if (old != null) {
                return outcome(source, SourceStatus.STALE, old, saved.get().fetchedAt(),
                        "Không lấy được giá mới, đang hiện kết quả đã lưu");
            }
            return failed(source, SourceStatus.ERROR, "Không lấy được dữ liệu từ " + source.displayName());
        }
    }

    private static Outcome outcome(ShoppingSource source, SourceStatus status, SourceResult result, Instant at, String message) {
        return new Outcome(new SourceReport(source.code(), source.displayName(), status, result.offers().size(),
                result.unavailable(), at, message), result.offers());
    }

    private static Outcome failed(ShoppingSource source, SourceStatus status, String message) {
        return new Outcome(new SourceReport(source.code(), source.displayName(), status, 0, 0, null, message), List.of());
    }

    private SourceResult read(String payload) {
        try {
            return mapper.readValue(payload, SourceResult.class);
        } catch (JsonProcessingException e) {
            return null; // định dạng cũ, coi như chưa lưu
        }
    }
}
