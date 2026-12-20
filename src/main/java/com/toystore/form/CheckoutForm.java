package com.toystore.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CheckoutForm {

    @NotBlank(message = "Vui lòng chọn phương thức thanh toán.")
    private String paymentMethod;

    @Size(max = 40, message = "Mã voucher quá dài.")
    private String voucherCode;

    @Size(max = 300, message = "Ghi chú không được vượt quá 300 ký tự.")
    private String note;

    @NotBlank
    @Size(max = 36)
    private String requestToken;
}
