package com.nhom10.tmdt.dto.admin.dashboard;

import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.model.*;
import java.time.LocalDateTime;
import java.util.*;

/** Chỉ lấy các cột kế toán; không nạp tài khoản, ảnh, kho hay công thức của từng đơn. */
public record ReportOrderLine(Long orderId, OrderStatus status, PaymentStatus paymentStatus,
        PaymentMethod paymentMethod, Double totalPrice, Long payableAmountVnd, Double shippingFee,
        Double discountAmount, Double platformFeeRate, Long paidAttemptId,
        LocalDateTime createdAt, LocalDateTime deliveredAt, CancelReason cancelReason,
        Long itemId, Integer quantity, Double unitPrice, Long productId, String productName,
        ProductType productType, Long factoryId, String factoryName, Long categoryId, String categoryName) {

    public static List<ReportOrderLine> fromOrder(Order order) {
        List<ReportOrderLine> rows = new ArrayList<>();
        var items = order.getOrderItems();
        if (items == null || items.isEmpty()) rows.add(from(order, null));
        else for (var item : items) rows.add(from(order, item));
        return rows;
    }

    private static ReportOrderLine from(Order order, OrderItem item) {
        var product = item == null ? null : item.getProduct();
        var factory = product == null ? null : product.getFactory();
        var category = product == null ? null : product.getCategory();
        return new ReportOrderLine(order.getId(), order.getStatus(), order.getPaymentStatus(), order.getPaymentMethod(),
                order.getTotalPrice(), order.getPayableAmountVnd(), order.getShippingFee(), order.getDiscountAmount(),
                order.getPlatformFeeRate(), order.getPaidAttemptId(), order.getCreatedAt(), order.getDeliveredAt(), order.getCancelReason(),
                item == null ? null : item.getId(), item == null ? null : item.getQuantity(), item == null ? null : item.getUnitPrice(),
                product == null ? null : product.getId(), product == null ? null : product.getName(), product == null ? null : product.getProductType(),
                factory == null ? null : factory.getId(), factory == null ? null : factory.getName(),
                category == null ? null : category.getId(), category == null ? null : category.getName());
    }

    /** Đối tượng tính toán tách khỏi JPA, tái sử dụng đúng quy tắc phân bổ VND của đối soát. */
    public static Map<Long, Order> toOrders(List<ReportOrderLine> rows) {
        Map<Long, Order> orders = new LinkedHashMap<>();
        Map<Long, Product> products = new HashMap<>();
        for (var row : rows) {
            var order = orders.computeIfAbsent(row.orderId(), id -> Order.builder().id(id)
                    .status(row.status()).paymentStatus(row.paymentStatus()).paymentMethod(row.paymentMethod())
                    .totalPrice(row.totalPrice()).payableAmountVnd(row.payableAmountVnd()).shippingFee(row.shippingFee())
                    .discountAmount(row.discountAmount()).platformFeeRate(row.platformFeeRate()).paidAttemptId(row.paidAttemptId())
                    .createdAt(row.createdAt()).deliveredAt(row.deliveredAt()).cancelReason(row.cancelReason())
                    .orderItems(new ArrayList<>()).build());
            if (row.itemId() == null) continue;
            Product product = row.productId() == null ? null : products.computeIfAbsent(row.productId(), id ->
                    Product.builder().id(id).name(row.productName()).productType(row.productType())
                            .factory(row.factoryId() == null ? null : Factory.builder().id(row.factoryId()).name(row.factoryName()).build())
                            .category(row.categoryId() == null ? null : Category.builder().id(row.categoryId()).name(row.categoryName()).build()).build());
            order.getOrderItems().add(OrderItem.builder().id(row.itemId()).order(order).product(product)
                    .quantity(row.quantity() == null ? 0 : row.quantity()).unitPrice(row.unitPrice() == null ? 0 : row.unitPrice()).build());
        }
        return orders;
    }
}
