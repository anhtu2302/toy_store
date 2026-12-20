package com.toystore.form;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class InventoryImportForm {
    @NotBlank
    private String supplierName;
    private String note;
    @Valid
    @NotEmpty
    private List<InventoryLineForm> items = new ArrayList<>();

    @Data
    public static class InventoryLineForm {
        @NotBlank
        private String toyCode;
        @NotNull
        @Positive
        private Integer quantity;
        @NotNull
        @Positive
        private Long importPrice;
    }
}
