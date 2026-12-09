package com.dev.engine;

import com.dev.dto.PriceResultResponse;
import com.dev.dto.ScrapeEvidence;
import com.dev.parser.VietnamesePriceParser;
import com.dev.service.ScraperFacadeService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Map;

/**
 * Scraper giá dùng chung cho mọi website: lấy giá theo CSS selector cấu hình trong
 * crawler_domain_config. Nếu selector không có hoặc không khớp, thử đọc dữ liệu có cấu trúc
 * mà đa số shop đều nhúng sẵn (JSON-LD schema.org Product, meta product:price, itemprop=price).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GenericSelectorPriceScraper implements PriceScraper {

    private final ScraperFacadeService scraperFacadeService;
    private final ObjectMapper objectMapper;

    @Override
    public boolean supports(String platform) {
        return platform == null
                || "GENERIC".equalsIgnoreCase(platform)
                || "WEBSITE".equalsIgnoreCase(platform);
    }

    @Override
    public boolean isFallback() {
        return true;
    }

    @Override
    public PriceResultResponse fetchPrice(String url) {
        ScraperFacadeService.ScrapeOutput output = scraperFacadeService.scrapeWithHtml(url);
        String html = output.html();
        Map<String, String> fields = output.fields();

        Document doc = Jsoup.parse(html == null ? "" : html, url);
        StructuredOffer offer = readStructuredOffer(doc);

        BigDecimal price = VietnamesePriceParser.parse(fields.get("price"));
        if (price == null) {
            price = offer.price();
        }

        if (price == null) {
            log.warn("Không tìm thấy giá trên {} (selector: {}, structured data: không có)", url, fields.get("price"));
        }

        return PriceResultResponse.builder()
                .regularPrice(price)
                .salePrice(null)
                .effectivePrice(price)
                .inStock(offer.inStock())
                .promotionText(null)
                .available(price != null && price.signum() > 0)
                .evidence(new ScrapeEvidence(html, "text/html; charset=UTF-8"))
                .build();
    }

    // =========================================================
    // STRUCTURED DATA
    // =========================================================

    private record StructuredOffer(BigDecimal price, Boolean inStock, String name) {
    }

    private StructuredOffer readStructuredOffer(Document doc) {
        for (Element script : doc.select("script[type=application/ld+json]")) {
            try {
                StructuredOffer offer = findProduct(objectMapper.readTree(script.data()));
                if (offer != null) {
                    return offer;
                }
            } catch (Exception e) {
                log.debug("Bỏ qua JSON-LD không hợp lệ: {}", e.getMessage());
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
                attr(doc, "[itemprop=availability]", "href"),
                attr(doc, "[itemprop=availability]", "content")
        );
        return new StructuredOffer(VietnamesePriceParser.parse(metaPrice), parseAvailability(availability), null);
    }

    /**
     * Tìm node @type=Product trong JSON-LD (có thể nằm trong mảng hoặc @graph).
     */
    private StructuredOffer findProduct(JsonNode node) {
        if (node == null) {
            return null;
        }
        if (node.isArray()) {
            for (JsonNode child : node) {
                StructuredOffer found = findProduct(child);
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
                offer.path("price").asText(null),
                offer.path("lowPrice").asText(null),
                offer.path("priceSpecification").path("price").asText(null)
        );
        BigDecimal price = rawPrice == null ? null : VietnamesePriceParser.parse(rawPrice);
        if (price == null) {
            return null;
        }
        return new StructuredOffer(
                price,
                parseAvailability(offer.path("availability").asText(null)),
                node.path("name").asText(null)
        );
    }

    private boolean typeContains(JsonNode type, String expected) {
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

    private Boolean parseAvailability(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.toLowerCase(Locale.ROOT);
        if (v.contains("outofstock") || v.contains("out of stock") || v.contains("soldout") || v.contains("discontinued")) {
            return false;
        }
        if (v.contains("instock") || v.contains("in stock") || v.contains("limitedavailability") || v.contains("preorder")) {
            return true;
        }
        return null;
    }

    // =========================================================
    // HELPERS
    // =========================================================

    private static String attr(Document doc, String selector, String attribute) {
        Element element = doc.selectFirst(selector);
        return element == null ? null : element.attr(attribute);
    }

    private static String text(Document doc, String selector) {
        Element element = doc.selectFirst(selector);
        return element == null ? null : element.text();
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }
}
