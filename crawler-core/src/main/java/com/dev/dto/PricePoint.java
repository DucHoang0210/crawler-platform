package com.dev.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Một điểm trên biểu đồ lịch sử giá. */
public record PricePoint(Long listingId, BigDecimal price, LocalDateTime at) {
}
