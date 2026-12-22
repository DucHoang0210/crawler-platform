package com.dev.shopping;

import com.dev.engine.ScrapeFailedException;
import com.dev.shopping.ProductMatcher.Match;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * FPT Shop. robots.txt cấm trang tìm kiếm nên chọn sản phẩm từ sitemap từng ngành hàng.
 * Một trang điện thoại chứa giá và tồn kho của mọi dung lượng, màu.
 */
@Component
@RequiredArgsConstructor
public class FptShoppingSource implements ShoppingSource {

    static final String SITE = "https://fptshop.com.vn/";
    private static final String PHONES = "dien-thoai";
    private static final String LAPTOPS = "may-tinh-xach-tay";
    private static final Duration REFRESH = Duration.ofDays(1);
    private static final int MAX_PAGES = 12; // tên trong sitemap thường thiếu RAM, card nên phải mở trang mới biết
    private static final int PARALLEL_PAGES = 4;

    private static final Pattern LOC = Pattern.compile("<loc>\\s*" + Pattern.quote(SITE) + "([^<\\s]+)\\s*</loc>");
    private static final Pattern STREAMED = Pattern.compile("^\\s*self\\.__next_f\\.push\\((\\[.*])\\)\\s*;?\\s*$", Pattern.DOTALL);
    private static final Pattern SKU_START = Pattern.compile("\\{\"code\":\"\\d+\",\"name\":\"");

    private final ShoppingHttpClient http;
    private final ShoppingCacheStore cache;
    private final ObjectMapper mapper;

    @Override
    public String code() {
        return "FPT";
    }

    @Override
    public String displayName() {
        return "FPT Shop";
    }

    @Override
    public SourceResult search(ProductSpec query, ItemCondition condition) {
        if (condition != ItemCondition.NEW) {
            return new SourceResult(List.of(), 0); // máy cũ nằm ở khu khác, sitemap này chỉ có máy mới
        }
        List<String> categories = switch (query.type()) {
            case PHONE -> List.of(PHONES);
            case LAPTOP -> List.of(LAPTOPS);
            case UNKNOWN -> List.of(PHONES, LAPTOPS);
        };
        List<String> urls = new ArrayList<>();
        for (String category : categories) {
            CellphonesShoppingSource.candidates(query, condition, slugs(category)).stream()
                    .limit(MAX_PAGES).forEach(slug -> urls.add(SITE + category + "/" + slug));
        }
        List<Offer> offers = new ArrayList<>();
        int unavailable = 0;
        for (Page page : PageLoader.load(urls, PARALLEL_PAGES, url -> parsePage(http.get(url), url, query))) {
            offers.addAll(page.offers());
            unavailable += page.stopped() ? 1 : 0;
        }
        return new SourceResult(offers, unavailable);
    }

    private List<String> slugs(String category) {
        String key = "FPT:" + category;
        ShoppingCacheStore.Entry saved = cache.get(key).orElse(null);
        if (saved != null && saved.fetchedAt().isAfter(Instant.now().minus(REFRESH))) {
            return saved.payload().lines().toList();
        }
        try {
            Matcher m = LOC.matcher(http.get(SITE + "products/sitemap-" + category + ".xml"));
            List<String> slugs = new ArrayList<>();
            while (m.find()) {
                if (m.group(1).startsWith(category + "/")) {
                    slugs.add(m.group(1).substring(category.length() + 1));
                }
            }
            if (slugs.isEmpty()) {
                throw new ScrapeFailedException("Sitemap FPT Shop không có sản phẩm nào", null);
            }
            cache.put(key, String.join("\n", slugs));
            return slugs;
        } catch (ScrapeFailedException e) {
            if (saved != null) {
                return saved.payload().lines().toList();
            }
            throw e;
        }
    }

    /** stopped: đúng sản phẩm đang tìm nhưng trang không còn giá. */
    record Page(List<Offer> offers, boolean stopped) {
    }

    Page parsePage(String html, String url, ProductSpec query) {
        ProductPage page = ProductPage.parse(html, url, mapper);
        // Các màu cùng phiên bản chỉ giữ màu còn hàng rẻ nhất
        Map<String, Offer> cheapest = new LinkedHashMap<>();
        for (JsonNode sku : skus(page)) {
            Offer offer = skuOffer(page, sku, query);
            if (offer != null) {
                cheapest.merge(offer.storageGb() + "/" + offer.ramGb(), offer, FptShoppingSource::better);
            }
        }
        if (!cheapest.isEmpty()) {
            return new Page(List.copyOf(cheapest.values()), false);
        }
        JsonNode selling = page.product().path("offers");
        BigDecimal price = ProductPage.money(selling.path("price"));
        Offer single = offer(page, page.title(), url, price, null, null,
                selling.path("availability").asText().endsWith("InStock"), query, true);
        return single == null ? new Page(List.of(), false)
                : price == null ? new Page(List.of(), true)
                : new Page(List.of(single), false);
    }

    private Offer skuOffer(ProductPage page, JsonNode sku, ProductSpec query) {
        BigDecimal price = ProductPage.money(sku.path("price"));
        if (price == null) {
            return null;
        }
        String name = sku.path("displayName").asText();
        String full = sku.path("name").asText();
        String colour = full.startsWith(name) ? full.substring(name.length()).trim() : "";
        int stock = sku.path("inventory").asInt(0);
        // Bảng thông số trong trang là của phiên bản mặc định, không áp dung lượng đó cho phiên bản khác
        return offer(page, name, SITE + sku.path("slug").asText(), price, colour.isEmpty() ? null : colour,
                Math.max(stock, 0), stock > 0, query, false);
    }

    private Offer offer(ProductPage page, String name, String url, BigDecimal price, String option, Integer stock,
                        boolean inStock, ProductSpec query, boolean onlyVersion) {
        ProductSpec spec = ProductSpec.parse(name).withDetails(
                onlyVersion ? page.detail("Bộ nhớ trong", "Ổ cứng", "Dung lượng ổ cứng") : null,
                onlyVersion ? page.detail("Dung lượng RAM", "RAM") : null,
                page.detail("Chip xử lý (CPU)", "CPU"), page.detail("Card đồ hoạ", "Card đồ họa"), false);
        Match match = ProductMatcher.match(query, spec);
        if (match == Match.NO) {
            return null;
        }
        return new Offer(code(), displayName(), name, url, page.product().path("image").asText(null), price, null,
                spec.storageGb(), spec.ramGb(), spec.cpu(), spec.gpu(), spec.fiveG(), option, ItemCondition.NEW,
                page.rating(), page.reviewCount(), null, stock, inStock, displayName(), true, match == Match.EXACT);
    }

    /** Danh sách phiên bản nằm trong dữ liệu mà trang gửi kèm cho React, không có trong JSON-LD. */
    private List<JsonNode> skus(ProductPage page) {
        StringBuilder streamed = new StringBuilder();
        page.document().select("script").forEach(script -> {
            Matcher m = STREAMED.matcher(script.data());
            if (m.matches()) {
                try {
                    streamed.append(mapper.readTree(m.group(1)).path(1).asText());
                } catch (JsonProcessingException ignored) {
                    // đoạn không phải JSON thì không chứa giá
                }
            }
        });
        Map<String, JsonNode> skus = new LinkedHashMap<>();
        Matcher start = SKU_START.matcher(streamed);
        while (start.find()) {
            try (var parser = mapper.getFactory().createParser(streamed.substring(start.start()))) {
                JsonNode sku = mapper.readTree(parser);
                if (sku.has("displayName") && sku.has("slug") && sku.has("inventory") && sku.has("price")) {
                    skus.putIfAbsent(sku.path("code").asText(), sku);
                }
            } catch (java.io.IOException ignored) {
                // không phải phiên bản sản phẩm
            }
        }
        return List.copyOf(skus.values());
    }

    private static Offer better(Offer a, Offer b) {
        if (a.inStock() != b.inStock()) {
            return a.inStock() ? a : b;
        }
        return b.price().compareTo(a.price()) < 0 ? b : a;
    }
}
