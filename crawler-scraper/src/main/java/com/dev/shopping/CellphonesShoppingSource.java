package com.dev.shopping;

import com.dev.engine.ScrapeFailedException;
import com.dev.shopping.ProductMatcher.Match;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Chọn sản phẩm khớp trong danh mục CellphoneS rồi đọc giá từ dữ liệu JSON-LD trên trang sản phẩm. */
@Slf4j
@Component
@RequiredArgsConstructor
public class CellphonesShoppingSource implements ShoppingSource {

    private static final int MAX_PAGES = 12;
    private static final int PARALLEL_PAGES = 4;
    private static final Duration SKIP_DISCONTINUED = Duration.ofHours(24);

    private final ShoppingHttpClient http;
    private final CellphonesCatalog catalog;
    private final ObjectMapper mapper;

    /** Trang đã ngừng bán, khỏi tải lại trong 24 giờ. */
    private final Map<String, Instant> discontinued = new ConcurrentHashMap<>();

    /** Nội dung cần dùng của một trang sản phẩm; offer null khi trang không còn giá. */
    record Page(ProductSpec spec, Offer offer, List<String> categoryUrls) {
    }

    @Override
    public String code() {
        return "CELLPHONES";
    }

    @Override
    public String displayName() {
        return "CellphoneS";
    }

    @Override
    public String domain() {
        return "cellphones.com.vn";
    }

    @Override
    public SourceResult search(ProductSpec query, ItemCondition condition) {
        List<String> candidates = candidates(query, condition, catalog.slugs());
        if (candidates.isEmpty()) {
            return new SourceResult(List.of(), 0);
        }
        Map<String, Page> pages = new HashMap<>();
        if (candidates.size() > MAX_PAGES) {
            candidates = sellingFirst(candidates, query, pages);
        }
        List<String> chosen = candidates.stream().filter(slug -> !isDiscontinued(slug)).limit(MAX_PAGES).toList();
        int unavailable = (int) candidates.stream().filter(this::isDiscontinued).count();
        download(chosen, query, pages);

        List<Offer> offers = new ArrayList<>();
        for (String slug : chosen) {
            Page page = pages.get(slug);
            if (page == null || page.spec().condition() != condition
                    || ProductMatcher.match(query, page.spec()) == Match.NO) {
                continue;
            }
            if (page.offer() == null) {
                unavailable++;
            } else {
                offers.add(page.offer());
            }
        }
        return new SourceResult(offers, unavailable);
    }

    /** Lọc danh mục theo tên, đưa đúng phiên bản và tên gọn nhất lên trước. */
    static List<String> candidates(ProductSpec query, ItemCondition condition, List<String> slugs) {
        record Ranked(String slug, boolean unsure, int extraWords) {
        }
        String anchor = query.modelTokens().stream()
                .max(Comparator.comparingInt(String::length)).orElse("");
        List<Ranked> ranked = new ArrayList<>();
        for (String slug : slugs) {
            if (!slug.contains(anchor)) {
                continue; // lọc nhanh trước khi phân tích 65 nghìn tên
            }
            ProductSpec spec = ProductSpec.parse(slug.replace('-', ' '));
            if (spec.condition() != condition) {
                continue;
            }
            Match match = ProductMatcher.match(query, spec);
            if (match != Match.NO) {
                ranked.add(new Ranked(slug, match == Match.UNSURE,
                        spec.modelTokens().size() - query.modelTokens().size()));
            }
        }
        return ranked.stream()
                .sorted(Comparator.comparing(Ranked::unsure).thenComparingInt(Ranked::extraWords))
                .map(Ranked::slug)
                .toList();
    }

    /**
     * Laptop có hàng trăm mã đã ngừng bán vẫn nằm trong sitemap. Trang danh mục của dòng máy chỉ liệt kê hàng đang bán,
     * nên đọc trang đó để biết nên mở sản phẩm nào trước.
     */
    private List<String> sellingFirst(List<String> candidates, ProductSpec query, Map<String, Page> pages) {
        try {
            String first = candidates.get(0);
            Page sample = readPage(first, query);
            pages.put(first, sample);
            Set<String> selling = new LinkedHashSet<>();
            List<String> categories = sample.categoryUrls();
            for (int i = categories.size() - 1; i >= Math.max(1, categories.size() - 2); i--) {
                Document doc = Jsoup.parse(http.get(categories.get(i)), CellphonesCatalog.SITE);
                for (Element link : doc.select("a[href$=.html]")) {
                    String slug = link.absUrl("href").replace(CellphonesCatalog.SITE, "").replace(".html", "");
                    if (candidates.contains(slug)) {
                        selling.add(slug);
                    }
                }
            }
            selling.addAll(candidates);
            return List.copyOf(selling);
        } catch (ScrapeFailedException e) {
            log.warn("Không đọc được danh mục CellphoneS: {}", e.getMessage());
            return candidates;
        }
    }

    private void download(List<String> slugs, ProductSpec query, Map<String, Page> pages) {
        ExecutorService pool = Executors.newFixedThreadPool(PARALLEL_PAGES);
        try {
            Map<String, Future<Page>> running = new HashMap<>();
            for (String slug : slugs) {
                if (!pages.containsKey(slug)) {
                    running.put(slug, pool.submit(() -> readPage(slug, query)));
                }
            }
            ScrapeFailedException lastError = null;
            for (Map.Entry<String, Future<Page>> entry : running.entrySet()) {
                try {
                    pages.put(entry.getKey(), entry.getValue().get());
                } catch (ExecutionException e) {
                    lastError = new ScrapeFailedException(e.getCause().getMessage(), e.getCause());
                    log.warn("Không đọc được trang CellphoneS {}: {}", entry.getKey(), e.getCause().getMessage());
                }
            }
            if (pages.isEmpty() && lastError != null) {
                throw lastError;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ScrapeFailedException("Bị ngắt khi đọc CellphoneS", e);
        } finally {
            pool.shutdownNow();
        }
    }

    private boolean isDiscontinued(String slug) {
        Instant until = discontinued.get(slug);
        return until != null && until.isAfter(Instant.now());
    }

    private Page readPage(String slug, ProductSpec query) {
        String url = CellphonesCatalog.SITE + slug + ".html";
        Page page = parsePage(http.get(url), url, query);
        if (page.offer() == null) {
            discontinued.put(slug, Instant.now().plus(SKIP_DISCONTINUED));
        }
        return page;
    }

    Page parsePage(String html, String url, ProductSpec query) {
        JsonNode product = null;
        JsonNode breadcrumb = null;
        for (Element script : Jsoup.parse(html).select("script[type=application/ld+json]")) {
            JsonNode node;
            try {
                node = mapper.readTree(script.data());
            } catch (JsonProcessingException e) {
                continue;
            }
            String type = node.path("@type").asText();
            if ("Product".equals(type) && product == null) {
                product = node;
            } else if ("BreadcrumbList".equals(type) && breadcrumb == null) {
                breadcrumb = node;
            }
        }
        if (product == null) {
            throw new ScrapeFailedException("Trang CellphoneS không có dữ liệu sản phẩm: " + url, null);
        }

        List<String> categoryUrls = new ArrayList<>();
        if (breadcrumb != null) {
            for (JsonNode element : breadcrumb.path("itemListElement")) {
                String id = element.path("item").path("@id").asText();
                if (id.startsWith(CellphonesCatalog.SITE) && !id.equals(url)) {
                    categoryUrls.add(id);
                }
            }
        }
        String root = categoryUrls.size() > 1 ? categoryUrls.get(1) : "";
        boolean used = root.endsWith("/hang-cu.html");
        boolean device = used || root.endsWith("/mobile.html") || root.endsWith("/laptop.html");

        Map<String, String> details = new HashMap<>();
        for (JsonNode property : product.path("additionalProperty")) {
            details.putIfAbsent(property.path("name").asText(), property.path("value").asText());
        }
        String name = product.path("name").asText().trim();
        ProductSpec parsed = ProductSpec.parse(name).withDetails(
                details.getOrDefault("Bộ nhớ trong", details.get("Ổ cứng")),
                details.get("Dung lượng RAM"),
                details.get("Loại CPU"),
                details.get("Loại card đồ họa"),
                used); // itemCondition của trang luôn ghi NewCondition kể cả máy cũ, nên dựa vào danh mục
        ProductSpec spec = device ? parsed : new ProductSpec(parsed.type(), parsed.brand(), parsed.modelTokens(),
                parsed.storageGb(), parsed.ramGb(), parsed.cpu(), parsed.gpu(), parsed.fiveG(), parsed.condition(), true);

        JsonNode offer = product.path("offers");
        BigDecimal price = decimal(offer.path("price").asText());
        if (price == null) {
            return new Page(spec, null, categoryUrls);
        }
        JsonNode rating = product.path("aggregateRating");
        BigDecimal ratingValue = decimal(rating.path("ratingValue").asText());
        return new Page(spec, new Offer(code(), displayName(), name, url, product.path("image").asText(null),
                price, null,
                spec.storageGb(), spec.ramGb(), spec.cpu(), spec.gpu(), spec.fiveG(), null, spec.condition(),
                ratingValue == null ? null : ratingValue.doubleValue(),
                ratingValue == null ? null : rating.path("reviewCount").asInt(),
                null, null,
                offer.path("availability").asText().endsWith("InStock"),
                "CellphoneS", true,
                ProductMatcher.match(query, spec) == Match.EXACT), categoryUrls);
    }

    private static BigDecimal decimal(String text) {
        try {
            BigDecimal value = new BigDecimal(text);
            return value.signum() > 0 ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
