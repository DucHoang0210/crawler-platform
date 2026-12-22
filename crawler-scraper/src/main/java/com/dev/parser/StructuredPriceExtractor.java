package com.dev.parser;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * Đọc giá từ dữ liệu có cấu trúc mà đa số shop nhúng sẵn trong HTML:
 * JSON-LD schema.org Product, thẻ meta product:price / og:price, itemprop=price.
 * Dùng chung cho scraper generic (URL bất kỳ) và các scraper riêng theo sàn.
 */
public final class StructuredPriceExtractor {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private StructuredPriceExtractor() {
    }

    public record Offer(BigDecimal price, BigDecimal regularPrice, Boolean inStock, String name) {
        public static final Offer EMPTY = new Offer(null, null, null, null);
    }

    public static Offer extract(Document doc) {
        for (Element script : doc.select("script[type=application/ld+json]")) {
            try {
                Offer offer = findProduct(MAPPER.readTree(script.data()));
                if (offer != null) {
                    return offer;
                }
            } catch (Exception ignored) {
                // JSON-LD lỗi cú pháp: bỏ qua, thử nguồn khác
            }
        }

        String metaPrice = firstNonBlank(
                attr(doc, "meta[property=product:price:amount]", "content"),
                attr(doc, "meta[property=og:price:amount]", "content"),
                attr(doc, "[itemprop=price]", "content"),
                text(doc, "[itemprop=price]")
        );
        String availability = firstNonBlank(
                attr(doc, "meta[property=product:availability]", "content"),
                attr(doc, "meta[property=og:availability]", "content"),
                attr(doc, "[itemprop=availability]", "href"),
                attr(doc, "[itemprop=availability]", "content")
        );
        return new Offer(
                VietnamesePriceParser.parse(metaPrice),
                null,
                parseAvailability(availability),
                pageTitle(doc)
        );
    }

    /** Tên sản phẩm từ og:title, rồi h1, rồi thẻ title. */
    public static String pageTitle(Document doc) {
        return firstNonBlank(
                attr(doc, "meta[property=og:title]", "content"),
                text(doc, "h1"),
                doc.title()
        );
    }

    private static Offer findProduct(JsonNode node) {
        if (node == null) {
            return null;
        }
        if (node.isArray()) {
            for (JsonNode child : node) {
                Offer found = findProduct(child);
                if (found != null) {
                    return found;
                }
            }
            return null;
        }
        if (node.has("@graph")) {
            return findProduct(node.get("@graph"));
        }
        if (!typeContains(node.path("@type"), "product")) {
            return null;
        }
        JsonNode offers = node.path("offers");
        JsonNode offer = offers.isArray() && !offers.isEmpty() ? offers.get(0) : offers;
        String rawPrice = firstNonBlank(
                priceText(offer.path("price")),
                priceText(offer.path("lowPrice")),
                priceText(offer.path("priceSpecification").path("price"))
        );
        BigDecimal price = rawPrice == null ? null : VietnamesePriceParser.parse(rawPrice);
        if (price == null) {
            // ProductGroup (TGDĐ từ 12/2026): giá nằm trong từng biến thể hasVariant[].offers
            Offer variant = findProduct(node.path("hasVariant"));
            if (variant != null && variant.name() == null) {
                return new Offer(variant.price(), variant.regularPrice(), variant.inStock(),
                        node.path("name").asText(null));
            }
            return variant;
        }
        String rawHigh = priceText(offer.path("highPrice"));
        BigDecimal high = rawHigh == null ? null : VietnamesePriceParser.parse(rawHigh);
        return new Offer(
                price,
                high != null && high.compareTo(price) > 0 ? high : null,
                parseAvailability(offer.path("availability").asText(null)),
                node.path("name").asText(null)
        );
    }

    /** Hoàng Hà Mobile ghi 33490000.0; asText() đổi thành "3.349E7" và bị đọc nhầm là 3.349đ. */
    private static String priceText(JsonNode node) {
        return node.isNumber() ? node.decimalValue().setScale(0, RoundingMode.HALF_UP).toPlainString() : node.asText(null);
    }

    private static boolean typeContains(JsonNode type, String expected) {
        if (type.isArray()) {
            for (JsonNode t : type) {
                if (t.asText("").toLowerCase(Locale.ROOT).contains(expected)) {
                    return true;
                }
            }
            return false;
        }
        return type.asText("").toLowerCase(Locale.ROOT).contains(expected);
    }

    public static Boolean parseAvailability(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.toLowerCase(Locale.ROOT).replace("_", "").replace(" ", "");
        if (v.contains("outofstock") || v.contains("soldout") || v.contains("discontinued") || v.contains("hethang")) {
            return false;
        }
        if (v.contains("instock") || v.contains("available") || v.contains("limitedavailability") || v.contains("preorder")) {
            return true;
        }
        return null;
    }

    public static String attr(Document doc, String selector, String attribute) {
        Element element = doc.selectFirst(selector);
        return element == null ? null : element.attr(attribute);
    }

    public static String text(Document doc, String selector) {
        Element element = doc.selectFirst(selector);
        return element == null ? null : element.text();
    }

    public static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }
}
