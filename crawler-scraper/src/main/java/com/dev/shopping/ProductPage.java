package com.dev.shopping;

import com.dev.engine.ScrapeFailedException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Phần dùng chung khi đọc trang sản phẩm: tiêu đề, dữ liệu JSON-LD và bảng thông số. */
record ProductPage(Document document, String title, JsonNode product, Map<String, String> details) {

    static ProductPage parse(String html, String url, ObjectMapper mapper) {
        ProductPage page = read(html, mapper);
        if (page.product().isMissingNode()) {
            throw new ScrapeFailedException("Trang không có dữ liệu sản phẩm: " + url, null);
        }
        return page;
    }

    /** Cho trang có JSON-LD không đáng tin: chỉ cần tiêu đề, thông số đọc từ bảng trên trang. */
    static ProductPage parseShown(String html, String url, ObjectMapper mapper, String row, String name, String value) {
        ProductPage page = parseShown(html, url, mapper);
        for (Element line : page.document().select(row)) {
            page.details().putIfAbsent(line.select(name).text(), line.select(value).text());
        }
        return page;
    }

    static ProductPage parseShown(String html, String url, ObjectMapper mapper) {
        ProductPage page = read(html, mapper);
        if (page.title().isEmpty()) {
            throw new ScrapeFailedException("Trang không có tên sản phẩm: " + url, null);
        }
        return page;
    }

    private static ProductPage read(String html, ObjectMapper mapper) {
        Document document = Jsoup.parse(html);
        JsonNode product = product(document, mapper);
        Map<String, String> details = new LinkedHashMap<>();
        for (JsonNode property : product.path("additionalProperty")) {
            // Tên và giá trị thông số đôi khi chứa thẻ <a>
            details.putIfAbsent(Jsoup.parse(property.path("name").asText()).text(),
                    Jsoup.parse(property.path("value").asText()).text());
        }
        Element heading = document.selectFirst("h1");
        String title = heading == null || heading.text().isBlank() ? product.path("name").asText() : heading.text();
        return new ProductPage(document, title.replaceAll("\\s+", " ").trim(), product, details);
    }

    private static JsonNode product(Document document, ObjectMapper mapper) {
        for (Element script : document.select("script[type=application/ld+json]")) {
            JsonNode node;
            try {
                node = mapper.readTree(script.data());
            } catch (JsonProcessingException e) {
                continue;
            }
            for (JsonNode item : node.has("@graph") ? node.path("@graph") : List.of(node)) {
                String type = item.path("@type").asText();
                if ("Product".equals(type) || "ProductGroup".equals(type)) {
                    return item;
                }
            }
        }
        return MissingNode.getInstance();
    }

    /** Giá đang hiện trên trang, ví dụ "33.790.000₫". */
    BigDecimal shownPrice(String selector) {
        Element element = document.selectFirst(selector);
        String digits = element == null ? "" : element.text().replaceAll("\\D", "");
        return digits.isEmpty() || digits.matches("0+") ? null : new BigDecimal(digits);
    }

    String image() {
        JsonNode image = product.path("image");
        JsonNode first = image.isArray() ? image.path(0) : image;
        if (first.isTextual()) {
            return first.asText();
        }
        String shared = document.select("meta[property=og:image]").attr("content");
        return shared.isEmpty() ? null : shared;
    }

    String detail(String... names) {
        for (String name : names) {
            String value = details.get(name);
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    /** Có trang ghi 5 sao khi chưa có đánh giá nào, trường hợp đó coi như không có dữ liệu. */
    Double rating() {
        JsonNode rating = product.path("aggregateRating");
        double value = rating.path("ratingValue").asDouble(0);
        return value > 0 && rating.path("reviewCount").asInt(0) > 0 ? value : null;
    }

    Integer reviewCount() {
        return rating() == null ? null : product.path("aggregateRating").path("reviewCount").asInt();
    }

    /** Số trong JSON-LD có trang ghi dạng chữ: "31999000.00". */
    static BigDecimal amount(JsonNode node) {
        String text = node.isNumber() ? node.decimalValue().toPlainString() : node.asText().trim();
        if (!text.matches("\\d+(?:\\.\\d+)?")) {
            return null;
        }
        BigDecimal value = new BigDecimal(text).setScale(0, java.math.RoundingMode.HALF_UP);
        return value.signum() > 0 ? value : null;
    }

    static BigDecimal money(JsonNode node) {
        return node.isNumber() && node.asLong() > 0 ? node.decimalValue() : null;
    }

    static BigDecimal higher(BigDecimal original, BigDecimal price) {
        return original != null && original.compareTo(price) > 0 ? original : null;
    }
}
