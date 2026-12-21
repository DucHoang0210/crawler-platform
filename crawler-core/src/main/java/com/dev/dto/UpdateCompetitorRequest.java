package com.dev.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record UpdateCompetitorRequest(

        /** Bỏ trống hoặc AUTO để tự nhận diện từ URL. */
        String platform,

        @NotBlank
        String competitorName,

        @NotBlank
        String productUrl,

        @NotNull
        @Positive
        @DecimalMax("100")
        BigDecimal alertThresholdPercent,

        /** false để tạm ngừng theo dõi. Bỏ trống thì giữ nguyên. */
        Boolean active

) {
}
