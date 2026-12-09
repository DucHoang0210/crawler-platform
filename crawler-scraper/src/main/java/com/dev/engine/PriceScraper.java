package com.dev.engine;

import com.dev.dto.PriceResultResponse;

public interface PriceScraper {
    boolean supports(String source);

    PriceResultResponse fetchPrice(String url);

    /**
     * Scraper dự phòng: được dùng khi không có scraper riêng nào hỗ trợ platform.
     */
    default boolean isFallback() {
        return false;
    }

}
