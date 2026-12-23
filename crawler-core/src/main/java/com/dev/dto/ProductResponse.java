package com.dev.dto;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record ProductResponse(

        Long id,

        String sku,

        String productName,

        BigDecimal ownPrice,

        boolean autoScan,

        /** Vì sao tên này không tự quét được, null nếu quét được. */
        String autoScanProblem,

        String itemCondition,

        String comparedVersion,

        LocalDateTime lastScannedAt,

        String lastScanMessage

) implements Serializable {
    private static final long serialVersionUID = 1L;
}
