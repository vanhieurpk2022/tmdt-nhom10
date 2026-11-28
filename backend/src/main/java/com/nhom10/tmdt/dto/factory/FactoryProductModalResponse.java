package com.nhom10.tmdt.dto.factory;

import com.nhom10.tmdt.enums.ProductStatus;
import com.nhom10.tmdt.enums.ProductType;
import lombok.Builder;
import java.math.BigDecimal;

@Builder
public record FactoryProductModalResponse(
      Long id,
      String name,
                                          Long categoryId,
                                          ProductType type,
                                          ProductStatus status,
                                          String description,
                                          String[] imageUrls,
                                          BigDecimal mixingPricePerMl,
                                          BigDecimal mixingStockMl) {
}
