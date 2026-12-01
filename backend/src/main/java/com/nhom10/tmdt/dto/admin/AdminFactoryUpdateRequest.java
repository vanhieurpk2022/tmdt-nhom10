package com.nhom10.tmdt.dto.admin;

import jakarta.validation.constraints.*;
import java.time.LocalDateTime;

public record AdminFactoryUpdateRequest(
    @NotBlank @Size(max = 255) String name,
    @NotBlank @Size(max = 255) String address,
    @Pattern(regexp = "^$|0[0-9]{9,10}",message = "Số điện thoại phải có 10–11 chữ số và bắt đầu bằng 0") String phone,
    @Size(max = 255) String representative,
    @Size(max = 255) String identity,
    @Size(max = 255) String description,
    @NotNull @Min(0) @Max(1) Integer typeFactory,
    LocalDateTime expectedUpdatedAt
) {}
