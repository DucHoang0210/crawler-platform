package com.dev.source;

import com.dev.dto.PriceResultResponse;
import com.dev.dto.ScrapeEvidence;
import com.dev.engine.PriceScraper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lấy giá Tiki qua API JSON công khai mà chính trang sản phẩm Tiki gọi
 * (https://tiki.vn/api/v2/products/{id}), nhanh và ổn định hơn render HTML.
 */
@Slf4j
@Component
public class TikiPriceScraper implements PriceScraper {

    private static final Pattern PRODUCT_ID = Pattern.compile("-p(\\d+)\\.html");
    private static final Pattern SPID = Pattern.compile("[?&]spid=(\\d+)");
    private static final String API = "https://tiki.vn/api/v2/products/";

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public boolean supports(String source) {
        return "TIKI".equalsIgnoreCase(source);
    }

    @Override
    public PriceResultResponse fetchPrice(String url) {
        String apiUrl = apiUrl(url);
        HttpRequest request = HttpRequest.newBuilder(URI.create(apiUrl))
                .timeout(Duration.ofSeconds(20))
                // Tường lửa của Tiki trả 403 cho User-Agent giả trình duyệt, nên khai đúng là bot
                .header("User-Agent", "PriceCompareBot/1.0")
                .header("Accept", "application/json")
                .header("Accept-Language", "vi-VN,vi;q=0.9")
                .header("Referer", url)
                .GET()
                .build();
        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("Tiki API trả về HTTP " + response.statusCode() + " cho " + apiUrl);
            }
            return parse(objectMapper.readTree(response.body()), response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Bị ngắt khi gọi Tiki API", e);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Không gọi được Tiki API: " + e.getMessage(), e);
        }
    }

    /** Chuyển URL trang sản phẩm thành URL API. Ví dụ ...-p271966786.html?spid=271966787. */
    static String apiUrl(String productUrl) {
        Matcher id = PRODUCT_ID.matcher(productUrl);
        if (!id.find()) {
            throw new IllegalArgumentException("URL Tiki không có mã sản phẩm dạng -p<số>.html: " + productUrl);
        }
        Matcher spid = SPID.matcher(productUrl);
        return API + id.group(1) + (spid.find() ? "?spid=" + spid.group(1) : "");
    }

    static PriceResultResponse parse(JsonNode json, String rawBody) {
        BigDecimal price = decimal(json.path("price"));
        if (price == null || price.signum() <= 0) {
            throw new IllegalStateException("Tiki API không có giá cho sản phẩm " + json.path("id").asText("?"));
        }
        BigDecimal listPrice = decimal(json.path("list_price"));
        if (listPrice == null) {
            listPrice = decimal(json.path("original_price"));
        }
        boolean onSale = listPrice != null && listPrice.compareTo(price) > 0;

        String status = json.path("inventory_status").asText("");
        Boolean inStock = status.isBlank() ? null : "available".equalsIgnoreCase(status);

        int discountRate = json.path("discount_rate").asInt(0);
        String promotion = discountRate > 0 ? "Giảm " + discountRate + "%" : null;

        return new PriceResultResponse(
                onSale ? listPrice : price,
                onSale ? price : null,
                price,
                inStock,
                promotion,
                true,
                new ScrapeEvidence(rawBody, "application/json; charset=UTF-8"),
                json.path("name").asText(null)
        );
    }

    private static BigDecimal decimal(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        try {
            return new BigDecimal(node.asText());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
