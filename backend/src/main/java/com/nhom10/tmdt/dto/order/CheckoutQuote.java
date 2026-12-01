package com.nhom10.tmdt.dto.order;

import java.util.List;

public record CheckoutQuote(long subtotalPrice, long shippingFee, long discountAmount, long totalPrice,
                            List<FactoryQuote> factories) {
    public record FactoryQuote(Long factoryId, String factoryName, long subtotalPrice, long shippingFee,
                               long discountAmount, long totalPrice, List<Long> cartItemIds) {}
}
