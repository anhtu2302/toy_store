package com.toystore.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CategoryAdminForm {
    private String categoryCode;
    private String parentCode;
    @NotBlank
    @Size(max = 100)
    private String name;
    private String description;
    private String recommendedAge;
    private Boolean active = true;
}
