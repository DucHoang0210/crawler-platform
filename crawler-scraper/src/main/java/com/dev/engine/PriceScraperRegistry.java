package com.dev.engine;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class PriceScraperRegistry {

    private final List<PriceScraper> scrapers;

    /**
     * Ưu tiên scraper riêng của platform (SHOPEE, DEMO...). Nếu không có,
     * dùng scraper chung đọc selector từ bảng crawler_domain_config.
     */
    public PriceScraper getScraper(
            String platform
    ) {

        return scrapers.stream()
                .filter(scraper -> !scraper.isFallback())
                .filter(scraper -> scraper.supports(platform))
                .findFirst()
                .or(() -> scrapers.stream()
                        .filter(PriceScraper::isFallback)
                        .findFirst())
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Unsupported platform: "
                                        + platform
                        )
                );
    }
}
