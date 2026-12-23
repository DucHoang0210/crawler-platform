package com.dev.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record CreateProductRequest(

        @NotBlank
        String sku,

        @NotBlank
        String productName,

        @NotNull
        @PositiveOrZero
        BigDecimal ownPrice,

        /** Bỏ trống là true. */
        Boolean autoScan,

        /** NEW hoặc USED, bỏ trống là NEW. */
        @Pattern(regexp = "NEW|USED")
        String itemCondition,

        /** Nhãn phiên bản muốn so sánh, lấy từ kết quả tìm kiếm. */
        @Size(max = 255)
        String comparedVersion

) {
}