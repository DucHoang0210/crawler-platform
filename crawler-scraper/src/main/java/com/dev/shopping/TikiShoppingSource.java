package com.dev.shopping;

import com.dev.engine.ScrapeFailedException;
import com.dev.shopping.ProductMatcher.Match;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Tìm trên Tiki qua API công khai, giới hạn trong ngành hàng điện thoại và laptop để loại phụ kiện ngay từ đầu. */
@Slf4j
@Component
@RequiredArgsConstructor
public class TikiShoppingSource implements ShoppingSource {

    private static final String API = "https://tiki.vn/api/v2/products";
    private static final String PHONES = "1795";
    private static final String LAPTOPS = "8095";
    private static final int MAX_DETAILS = 8;

    private final ShoppingHttpClient http;
    private final ObjectMapper mapper;

    @Override
    public String code() {
        return "TIKI";
    }

    @Override
    public String displayName() {
        return "Tiki";
    }

    @Override
    public String domain() {
        return "tiki.vn";
    }

    @Override
    public SourceResult search(ProductSpec query, ItemCondition condition) {
        List<String> categories = switch (query.type()) {
            case PHONE -> List.of(PHONES);
            case LAPTOP -> List.of(LAPTOPS);
            case UNKNOWN -> List.of(PHONES, LAPTOPS);
        };
        List<Offer> offers = new ArrayList<>();
        int unavailable = 0;
        int details = 0;
        for (String category : categories) {
            JsonNode items = read(API + "?limit=40&category=" + category + "&q="
                    + URLEncoder.encode(query.searchText(), StandardCharsets.UTF_8)).path("data");
            for (JsonNode item : items) {
                if (details >= MAX_DETAILS) {
                    break;
                }
                ProductSpec spec = ProductSpec.parse(item.path("name").asText());
                if (spec.condition() != condition || ProductMatcher.match(query, spec) == Match.NO) {
                    continue;
                }
                details++;
                List<Offer> found = toOffers(query, item, detail(item.path("id").asText()));
                if (found.isEmpty()) {
                    unavailable++;
                }
                offers.addAll(found);
            }
        }
        return new SourceResult(offers, unavailable);
    }

    /** Trang chi tiết mới có giá từng phiên bản. Lỗi ở đây chỉ làm thiếu phiên bản, không làm hỏng cả lượt tìm. */
    private JsonNode detail(String id) {
        try {
            return read(API + "/" + id);
        } catch (ScrapeFailedException e) {
            log.warn("Không đọc được chi tiết sản phẩm Tiki {}: {}", id, e.getMessage());
            return mapper.createObjectNode();
        }
    }

    List<Offer> toOffers(ProductSpec query, JsonNode item, JsonNode detail) {
        JsonNode variants = detail.path("configurable_products");
        if (!variants.isArray() || variants.isEmpty()) {
            Offer single = offer(query, item, detail, null);
            return single == null ? List.of() : List.of(single);
        }
        // Các màu cùng phiên bản chỉ giữ màu rẻ nhất
        Map<String, Offer> cheapest = new LinkedHashMap<>();
        for (JsonNode variant : variants) {
            Offer offer = offer(query, item, detail, variant);
            if (offer != null) {
                cheapest.merge(offer.storageGb() + "/" + offer.ramGb(), offer, TikiShoppingSource::better);
            }
        }
        return List.copyOf(cheapest.values());
    }

    private static Offer better(Offer a, Offer b) {
        if (a.inStock() != b.inStock()) {
            return a.inStock() ? a : b;
        }
        return b.price().compareTo(a.price()) < 0 ? b : a;
    }

    private Offer offer(ProductSpec query, JsonNode item, JsonNode detail, JsonNode variant) {
        JsonNode main = variant != null ? variant : detail.hasNonNull("price") ? detail : item;
        String name = main.path("name").asText(item.path("name").asText()).replaceAll("\\s+", " ").trim();
        ProductSpec spec = ProductSpec.parse(name);
        Match match = ProductMatcher.match(query, spec);
        BigDecimal price = money(main.path("price"));
        if (match == Match.NO || price == null) {
            return null;
        }
        String status = main.path("inventory_status").asText(detail.path("inventory_status").asText("available"));
        String seller = firstText(main.path("seller").path("name"), detail.path("current_seller").path("name"),
                item.path("seller_name"));
        int reviews = item.path("review_count").asInt(0);
        double rating = item.path("rating_average").asDouble(0);
        JsonNode sold = item.path("quantity_sold").path("value");
        return new Offer(code(), displayName(), name, url(item, variant),
                firstText(main.path("thumbnail_url"), item.path("thumbnail_url")),
                price, higher(money(main.path("original_price")), price),
                spec.storageGb(), spec.ramGb(), spec.cpu(), spec.gpu(), spec.fiveG(),
                variant == null ? null : firstText(variant.path("option1")),
                spec.condition(),
                reviews > 0 && rating > 0 ? rating : null, reviews,
                sold.isNumber() ? sold.asInt() : null,
                null, // API luôn trả 1000 làm mức mua tối đa, không phải tồn kho thật
                "available".equals(status),
                seller,
                "Tiki Trading".equalsIgnoreCase(seller) || item.path("is_from_official_store").asBoolean(false),
                match == Match.EXACT);
    }

    private static String url(JsonNode item, JsonNode variant) {
        String path = item.path("url_path").asText();
        if (variant != null) {
            path = path.replaceAll("\\?.*$", "") + "?spid=" + variant.path("id").asText();
        }
        return "https://tiki.vn/" + path;
    }

    private JsonNode read(String url) {
        String body = http.get(url);
        try {
            return mapper.readTree(body);
        } catch (JsonProcessingException e) {
            throw new ScrapeFailedException("Tiki trả về dữ liệu không đọc được", e);
        }
    }

    private static BigDecimal money(JsonNode node) {
        return node.isNumber() && node.asLong() > 0 ? node.decimalValue() : null;
    }

    private static BigDecimal higher(BigDecimal original, BigDecimal price) {
        return original != null && original.compareTo(price) > 0 ? original : null;
    }

    private static String firstText(JsonNode... nodes) {
        for (JsonNode node : nodes) {
            if (node.isTextual() && !node.asText().isBlank()) {
                return node.asText().trim();
            }
        }
        return null;
    }
}
