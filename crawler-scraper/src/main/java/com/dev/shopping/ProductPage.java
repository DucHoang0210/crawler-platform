package com.dev.shopping;

import com.dev.engine.ScrapeFailedException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/** Phần dùng chung khi đọc trang sản phẩm: tiêu đề, dữ liệu JSON-LD và bảng thông số. */
record ProductPage(Document document, String title, JsonNode product, Map<String, String> details) {

    static ProductPage parse(String html, String url, ObjectMapper mapper) {
        Document document = Jsoup.parse(html);
        for (Element script : document.select("script[type=application/ld+json]")) {
            JsonNode node;
            try {
                node = mapper.readTree(script.data());
            } catch (JsonProcessingException e) {
                continue;
            }
            String type = node.path("@type").asText();
            if (!"Product".equals(type) && !"ProductGroup".equals(type)) {
                continue;
            }
            Map<String, String> details = new LinkedHashMap<>();
            for (JsonNode property : node.path("additionalProperty")) {
                // Tên và giá trị thông số đôi khi chứa thẻ <a>
                details.putIfAbsent(Jsoup.parse(property.path("name").asText()).text(),
                        Jsoup.parse(property.path("value").asText()).text());
            }
            Element heading = document.selectFirst("h1");
            String title = heading == null || heading.text().isBlank() ? node.path("name").asText() : heading.text();
            return new ProductPage(document, title.replaceAll("\\s+", " ").trim(), node, details);
        }
        throw new ScrapeFailedException("Trang không có dữ liệu sản phẩm: " + url, null);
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

    static BigDecimal money(JsonNode node) {
        return node.isNumber() && node.asLong() > 0 ? node.decimalValue() : null;
    }

    static BigDecimal higher(BigDecimal original, BigDecimal price) {
        return original != null && original.compareTo(price) > 0 ? original : null;
    }
}
