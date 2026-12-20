package com.toystore.form;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

@Data
public class FlashSaleForm {
    @NotBlank
    private String toyCode;
    @NotNull
    @Positive
    private Long salePrice;
    @NotNull
    @Positive
    @Min(1)
    private Integer units;
    @NotNull
    @Positive
    @Min(1)
    private Integer durationMinutes;
}
