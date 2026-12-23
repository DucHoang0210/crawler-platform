package com.dev.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CompetitorResponse(

        Long id,

        Long productId,

        String platform,

        String competitorName,

        String productUrl,

        BigDecimal alertThresholdPercent,

        BigDecimal lastEffectivePrice,

        Boolean active,

        /** true: app tự tìm thấy; false: người dùng tự dán URL. */
        boolean autoTracked,

        String offerName,

        String imageUrl,

        Boolean inStock,

        BigDecimal rating,

        Integer reviewCount,

        Integer soldCount,

        LocalDateTime lastCrawledAt,

        /** SUCCESS, FAILED hoặc NOT_FOUND (lần cào gần nhất không còn thấy trên trang). */
        String lastCrawlStatus,

        String lastError

) {
}