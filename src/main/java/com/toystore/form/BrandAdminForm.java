package com.toystore.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class BrandAdminForm {
    private String brandCode;
    @NotBlank
    @Size(max = 100)
    private String name;
    private String originCountry;
    private Boolean active = true;
}
