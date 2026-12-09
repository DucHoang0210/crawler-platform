package com.dev.dto;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PriceAlertEvent {

    private Long alertId;

    /**
     * PRICE_DROP, PRICE_INCREASE, UNDERCUT_OWN_PRICE, OUT_OF_STOCK, BACK_IN_STOCK.
     * Null với payload cũ trong outbox, khi đó coi như PRICE_DROP.
     */
    private String alertType;

    private Long competitorListingId;

    private String platform;

    private String competitorName;

    private String productUrl;

    // Sản phẩm của mình
    private String productSku;

    private String productName;

    private BigDecimal ownPrice;

    private BigDecimal oldPrice;

    private BigDecimal newPrice;

    /**
     * Mức thay đổi tuyệt đối (%), luôn >= 0. Ý nghĩa phụ thuộc alertType.
     */
    private BigDecimal changePercent;

    /**
     * Giữ lại để tương thích với ERP webhook cũ; bằng changePercent.
     */
    private BigDecimal dropPercent;

    private BigDecimal thresholdPercent;

    private LocalDateTime observedAt;

    public String resolvedAlertType() {
        return alertType == null || alertType.isBlank() ? "PRICE_DROP" : alertType;
    }
}
