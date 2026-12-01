package com.nhom10.tmdt.dto.customscent;
import java.math.BigDecimal;

public record ScentProductItem(
        Long id,
        String name,
        String description,
        BigDecimal mixingPricePerMl,
        Long factoryId,
        String factoryName,
        Integer tier,
        BigDecimal mixingStockMl
) {}

