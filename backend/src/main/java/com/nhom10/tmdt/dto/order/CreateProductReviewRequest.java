package com.nhom10.tmdt.dto.order;

import jakarta.validation.constraints.*;

public record CreateProductReviewRequest(
        @NotNull(message = "Vui lòng chọn số sao")
        @Min(value = 1, message = "Số sao phải từ 1 đến 5")
        @Max(value = 5, message = "Số sao phải từ 1 đến 5") Integer rating,
        @Size(max = 2000, message = "Nhận xét tối đa 2.000 ký tự") String comment
) {}
