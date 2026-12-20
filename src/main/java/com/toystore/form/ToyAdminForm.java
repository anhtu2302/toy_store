package com.toystore.form;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ToyAdminForm {
    private String toyCode;
    private String slug;
    @NotBlank
    @Size(max = 160)
    private String name;
    @Size(max = 4000)
    private String description;
    @NotNull
    @Min(0)
    private Long basePrice;
    @NotNull
    @Min(0)
    private Integer discountPercent;
    @NotNull
    @Min(0)
    private Integer stockQuantity;
    @NotBlank
    private String categoryCode;
    @NotBlank
    private String brandCode;
    private String ageRange;
    @NotNull
    @Min(0)
    private Integer minAge;
    private String material;
    @NotBlank
    private String status;
    private String tags;
    private String imagePath;
}
