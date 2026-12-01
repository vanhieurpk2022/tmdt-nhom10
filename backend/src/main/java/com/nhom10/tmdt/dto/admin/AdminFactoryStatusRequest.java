package com.nhom10.tmdt.dto.admin;

import com.nhom10.tmdt.enums.FactoryStatus;
import jakarta.validation.constraints.*;

public record AdminFactoryStatusRequest(@NotNull FactoryStatus status, @NotNull FactoryStatus expectedStatus,
                                       @NotBlank @Size(min = 5,max = 500) String reason) {}
