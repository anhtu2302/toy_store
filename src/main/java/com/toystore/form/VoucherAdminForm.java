package com.toystore.form;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

@Data
public class VoucherAdminForm {
    @NotBlank(message = "Vui lòng nhập mã voucher.")
    @Size(max = 40, message = "Mã voucher không được vượt quá 40 ký tự.")
    private String voucherCode;
    @NotBlank
    @Size(max = 160)
    private String title;
    @NotBlank
    private String discountType;
    @NotBlank(message = "Vui lòng nhập giá trị voucher.")
    private String discountValue;
    @NotBlank(message = "Vui lòng nhập đơn tối thiểu.")
    private String minOrderValue;
    @NotNull
    @Min(1)
    private Integer usageLimit;
    @NotNull
    private LocalDate endDate;
    private Boolean active = true;
}
