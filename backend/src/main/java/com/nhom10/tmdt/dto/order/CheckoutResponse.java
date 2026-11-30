package com.nhom10.tmdt.dto.order;

import com.nhom10.tmdt.enums.PaymentMethod;
import java.time.LocalDateTime;
import java.util.List;

public record CheckoutResponse(Long id, long subtotalPrice, long shippingFee, long discountAmount,
                               long totalPrice, PaymentMethod paymentMethod, LocalDateTime createdAt,
                               List<OrderResponse> orders) {}
