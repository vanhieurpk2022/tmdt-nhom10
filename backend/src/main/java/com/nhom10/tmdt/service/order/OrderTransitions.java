package com.nhom10.tmdt.service.order;

import com.nhom10.tmdt.enums.OrderStatus;
import java.util.List;

/** Thanh toán và hoàn tiền có luồng riêng; xưởng chỉ chuyển tiếp tiến độ giao hàng. */
public final class OrderTransitions {
    private OrderTransitions() {}

    public static List<OrderStatus> next(OrderStatus current) {
        if (current == null) return List.of();
        return switch (current) {
            case PENDING_PAYMENT -> List.of(OrderStatus.CANCELLED);
            case PENDING -> List.of(OrderStatus.CONFIRMED, OrderStatus.CANCELLED);
            case CONFIRMED -> List.of(OrderStatus.PROCESSING, OrderStatus.CANCELLED);
            case PROCESSING -> List.of(OrderStatus.SHIPPED, OrderStatus.CANCELLED);
            case SHIPPED -> List.of(OrderStatus.DELIVERING);
            case DELIVERING -> List.of(OrderStatus.DELIVERED);
            case DELIVERED, CANCELLED, RETURNED, REFUNDED -> List.of();
        };
    }
}
