package com.toystore.form;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ReviewForm {

    @NotBlank
    private String toyCode;

    @NotBlank
    private String orderCode;

    @NotNull
    @Min(1)
    @Max(5)
    private Integer rating;

    @NotBlank(message = "Vui lòng nhập nội dung đánh giá.")
    @Size(min = 5, max = 1000, message = "Đánh giá cần từ 5 đến 1.000 ký tự.")
    private String comment;
}
