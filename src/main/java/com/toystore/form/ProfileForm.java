package com.toystore.form;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ProfileForm {

    @NotBlank(message = "Họ tên không được để trống.")
    @Size(max = 100, message = "Họ tên không được vượt quá 100 ký tự.")
    private String fullName;

    @NotBlank(message = "Vui lòng nhập số điện thoại.")
    @Pattern(regexp = "^[0-9+() -]{8,20}$", message = "Số điện thoại không hợp lệ.")
    private String phone;

    @NotBlank(message = "Vui lòng chọn giới tính.")
    @Pattern(regexp = "Nam|Nữ|Khác", message = "Vui lòng chọn giới tính hợp lệ.")
    private String gender;

    @NotNull(message = "Vui lòng nhập năm sinh.")
    @Min(value = 1900, message = "Năm sinh không hợp lệ.")
    private Integer birthYear;

    @Size(max = 120, message = "Địa chỉ quá dài.")
    private String street;

    @Size(max = 80, message = "Tên phường/xã quá dài.")
    private String ward;

    @Size(max = 80, message = "Tên quận/huyện quá dài.")
    private String district;

    @Size(max = 80, message = "Tên tỉnh/thành phố quá dài.")
    private String city;
}
