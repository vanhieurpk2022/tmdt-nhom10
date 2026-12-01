package com.nhom10.tmdt.dto.factory;

import jakarta.validation.constraints.*;
import java.text.Normalizer;
import java.util.Locale;

public record FactoryBankAccountRequest(
        @NotBlank(message = "Vui lòng nhập ngân hàng thụ hưởng")
        @Size(min = 2, max = 120, message = "Tên ngân hàng phải từ 2 đến 120 ký tự")
        @Pattern(regexp = "[^\\p{Cntrl}]+", message = "Tên ngân hàng không hợp lệ") String bankName,
        @NotBlank(message = "Vui lòng nhập số tài khoản")
        @Pattern(regexp = "[0-9]{4,30}", message = "Số tài khoản phải gồm 4–30 chữ số") String accountNumber,
        @NotBlank(message = "Vui lòng nhập tên chủ tài khoản")
        @Pattern(regexp = "[A-Z][A-Z ]{1,119}", message = "Tên chủ tài khoản phải gồm 2–120 ký tự chữ không dấu và dấu cách") String accountHolder,
        @NotNull(message = "Vui lòng xác nhận thông tin tài khoản")
        @AssertTrue(message = "Vui lòng xác nhận thông tin tài khoản") Boolean confirmed
) {
    public FactoryBankAccountRequest {
        bankName = bankName == null ? null : bankName.trim().replaceAll("\\s+", " ");
        accountNumber = accountNumber == null ? null : accountNumber.trim();
        accountHolder = accountHolder == null ? null : Normalizer.normalize(accountHolder, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replace('đ', 'D').replace('Đ', 'D')
                .trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }
}
