package com.dev.controller;

import com.dev.dto.PriceResultResponse;
import com.dev.dto.ScrapeRequest;
import com.dev.engine.PlatformDetector;
import com.dev.engine.PriceScraperRegistry;
import com.dev.service.ScraperFacadeService;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/scraper")
@RequiredArgsConstructor
public class ScraperController {

    private final ScraperFacadeService scraperFacadeService;
    private final PriceScraperRegistry priceScraperRegistry;

    /** Cào thô theo selector đã lưu của domain (dùng để thử selector). */
    @PostMapping
    public ResponseEntity<?> testScrape(@RequestBody ScrapeRequest request) {
        requireUrl(request.getUrl());
        Map<String, String> result = scraperFacadeService.executeScraping(request.getUrl());
        return ResponseEntity.ok(Map.of(
                "status", "SUCCESS",
                "targetUrl", request.getUrl(),
                "extractedData", result.entrySet().stream()
                        .filter(entry -> entry.getValue() != null)
                        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue))
        ));
    }

    public record PreviewRequest(String url, String platform) {
    }

    public record PreviewResponse(
            String url,
            String platform,
            String productName,
            BigDecimal regularPrice,
            BigDecimal salePrice,
            BigDecimal effectivePrice,
            Boolean inStock,
            String promotionText,
            boolean priceFound
    ) {
    }

    /**
     * Dán URL bất kỳ, xem ngay tên và giá đọc được (chưa lưu gì).
     * Sau đó frontend gọi POST /products/{id}/competitors với cùng URL và platform để theo dõi định kỳ.
     */
    @Operation(summary = "Quét thử một URL sản phẩm bất kỳ và trả về tên, giá")
    @PostMapping("/preview")
    public ResponseEntity<PreviewResponse> preview(@RequestBody PreviewRequest request) {
        requireUrl(request.url());
        String platform = PlatformDetector.resolve(request.platform(), request.url());
        PriceResultResponse result = priceScraperRegistry.getScraper(platform).fetchPrice(request.url().trim());
        return ResponseEntity.ok(new PreviewResponse(
                request.url().trim(),
                platform,
                result.productName(),
                result.regularPrice(),
                result.salePrice(),
                result.effectivePrice(),
                result.inStock(),
                result.promotionText(),
                result.effectivePrice() != null && result.effectivePrice().signum() > 0
        ));
    }

    private static void requireUrl(String url) {
        if (url == null || !url.trim().matches("(?i)^https?://\\S+$")) {
            throw new IllegalArgumentException("url phải là đường dẫn http(s) hợp lệ");
        }
    }
}
