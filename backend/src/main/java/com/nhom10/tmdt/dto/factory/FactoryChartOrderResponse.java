package com.nhom10.tmdt.dto.factory;

import com.nhom10.tmdt.enums.OrderStatus;

/**
 * DTO cho biểu đồ dashboard: mỗi bản ghi là 1 đơn hàng
 * với đủ thông tin để frontend nhóm theo ngày/tháng.
 */
public record FactoryChartOrderResponse(
        Long idOrder,
        String time,           // ngày hoàn tất theo giờ Việt Nam, ISO string
        int totalQuantity,     // tổng số chai hoàn tất
        double price,          // tiền hàng sau giảm giá, không gồm vận chuyển
        OrderStatus status
) {}
