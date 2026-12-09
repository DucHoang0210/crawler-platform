package com.dev.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Builder
public record PriceResultResponse (

    BigDecimal regularPrice,

    BigDecimal salePrice,

    BigDecimal effectivePrice,

    Boolean inStock,

    String promotionText,

    boolean available,

    ScrapeEvidence evidence,

    String productName
) {
    /** Constructor cũ (không có tên sản phẩm), giữ để không phải sửa các scraper cũ. */
    public PriceResultResponse(BigDecimal regularPrice, BigDecimal salePrice, BigDecimal effectivePrice,
                               Boolean inStock, String promotionText, boolean available, ScrapeEvidence evidence) {
        this(regularPrice, salePrice, effectivePrice, inStock, promotionText, available, evidence, null);
    }
}
