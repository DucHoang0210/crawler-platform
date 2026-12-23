package com.dev.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Data;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

@Data
public class UpdateProductRequest {
    @NotBlank
    public String productName;

    @NotNull
    @PositiveOrZero
    public BigDecimal ownPrice;

    /** Ba trường dưới bỏ trống thì giữ nguyên. */
    public Boolean autoScan;

    @Pattern(regexp = "NEW|USED")
    public String itemCondition;

    @Size(max = 255)
    public String comparedVersion;

}
