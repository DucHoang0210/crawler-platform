package com.dev.shopping;

import com.dev.engine.ScrapeFailedException;
import com.dev.shopping.ProductMatcher.Match;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jsoup.nodes.Element;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Phần chung của Thế Giới Di Động và Điện Máy Xanh: cùng công ty, cùng cấu trúc trang, khác giá. */
abstract class MwgShoppingSource implements ShoppingSource {

    private static final Duration SKIP_DISCONTINUED = Duration.ofHours(24);
    private static final Pattern PRICE = Pattern.compile("(\\d{1,3}(?:\\.\\d{3})+)\\s*[đ₫]");
    private static final Pattern SOLD = Pattern.compile("Đã bán\\s+([\\d.]+(?:,\\d+)?)\\s*(k|tr)?");

    private final ShoppingHttpClient http;
    private final MwgSearch search;
    private final ObjectMapper mapper;

    /** Trang đã ngừng bán, khỏi mở lại trong 24 giờ. */
    private final Map<String, Instant> discontinued = new ConcurrentHashMap<>();

    MwgShoppingSource(ShoppingHttpClient http, MwgSearch search, ObjectMapper mapper) {
        this.http = http;
        this.search = search;
        this.mapper = mapper;
    }

    abstract String productUrl(MwgSearch.Product product);

    abstract int maxPages();

    abstract int parallelPages();

    /** Chờ tới lượt nếu trang yêu cầu giãn cách giữa các lần gọi. */
    void waitTurn() {
    }

    @Override
    public SourceResult search(ProductSpec query, ItemCondition condition) {
        if (condition != ItemCondition.NEW) {
            return new SourceResult(List.of(), 0); // máy cũ bán ở khu riêng, chưa hỗ trợ
        }
        List<String> found = search.find(query).stream().map(this::productUrl).toList();
        List<String> urls = found.stream().filter(url -> !isDiscontinued(url)).limit(maxPages()).toList();
        List<Offer> offers = new ArrayList<>();
        int unavailable = (int) found.stream().filter(this::isDiscontinued).count();
        for (Page page : PageLoader.load(urls, parallelPages(), url -> readPage(url, query))) {
            if (page.offer() != null) {
                offers.add(page.offer());
            } else if (page.matches()) {
                unavailable++;
            }
        }
        return new SourceResult(offers, unavailable);
    }

    private boolean isDiscontinued(String url) {
        Instant until = discontinued.get(url);
        return until != null && until.isAfter(Instant.now());
    }

    private Page readPage(String url, ProductSpec query) {
        waitTurn();
        Page page = parsePage(http.get(url), url, query);
        if (page.matches() && page.offer() == null) {
            discontinued.put(url, Instant.now().plus(SKIP_DISCONTINUED));
        }
        return page;
    }

    /** offer null khi trang không còn giá hoặc không phải sản phẩm đang tìm. */
    record Page(boolean matches, Offer offer) {
    }

    Page parsePage(String html, String url, ProductSpec query) {
        ProductPage page = ProductPage.parse(html, url, mapper);
        // Trang giới thiệu riêng của máy cao cấp không có tiêu đề, chỉ có tên phiên bản trong JSON-LD
        String name = page.document().selectFirst("h1") != null ? page.title()
                : page.product().path("hasVariant").path(0).path("name").asText(page.title());
        ProductSpec spec = ProductSpec.parse(name).withDetails(
                page.detail("Dung lượng lưu trữ", "Ổ cứng"), page.detail("RAM"),
                page.detail("Công nghệ CPU"), page.detail("Card đồ họa"), false);
        Match match = ProductMatcher.match(query, spec);
        if (match == Match.NO) {
            return new Page(false, null);
        }
        JsonNode first = page.product().path("hasVariant").path(0);
        JsonNode selling = first.isMissingNode() ? page.product().path("offers") : first.path("offers");
        boolean inStock = selling.path("availability").asText().endsWith("InStock");
        for (JsonNode variant : page.product().path("hasVariant")) {
            inStock |= variant.path("offers").path("availability").asText().endsWith("InStock");
        }
        BigDecimal price = shownPrice(page);
        if (price == null) {
            if (inStock) {
                throw new ScrapeFailedException("Trang còn bán nhưng không đọc được giá: " + url, null);
            }
            return new Page(true, null);
        }
        return new Page(true, new Offer(code(), displayName(), name, url,
                image(first.isMissingNode() ? page.product() : first), price, null,
                spec.storageGb(), spec.ramGb(), spec.cpu(), spec.gpu(), spec.fiveG(), null, ItemCondition.NEW,
                page.rating(), page.reviewCount(), sold(html), null, inStock,
                displayName(), true, match == Match.EXACT));
    }

    /**
     * Giá người mua thấy: ô "Tạm tính", hoặc dòng "Giá:" ở trang giới thiệu riêng. Không lấy giá JSON-LD: có sản phẩm ghi 34.170.000đ trong JSON-LD
     * trong khi trang bán 31.990.000đ.
     */
    private static BigDecimal shownPrice(ProductPage page) {
        Element label = page.document().selectFirst("div:matchesOwn(^Tạm tính$), span:matchesOwn(^Giá:$)");
        Element value = label == null ? null : label.nextElementSibling();
        Matcher m = PRICE.matcher(value == null ? "" : value.text());
        return m.find() ? new BigDecimal(m.group(1).replace(".", "")) : null;
    }

    private static Integer sold(String html) {
        Matcher m = SOLD.matcher(html);
        if (!m.find()) {
            return null;
        }
        double number = Double.parseDouble(m.group(1).replace(".", "").replace(',', '.'));
        int unit = m.group(2) == null ? 1 : "k".equals(m.group(2)) ? 1_000 : 1_000_000;
        return (int) Math.min(Integer.MAX_VALUE, Math.round(number * unit));
    }

    private static String image(JsonNode product) {
        JsonNode image = product.path("image");
        JsonNode first = image.isArray() ? image.path(0) : image;
        return first.isTextual() ? first.asText() : first.path("url").asText(null);
    }

    static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ScrapeFailedException("Bị ngắt khi chờ tới lượt gọi", e);
        }
    }
}
