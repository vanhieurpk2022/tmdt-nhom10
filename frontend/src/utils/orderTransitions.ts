import { OrderStatus } from "../enums/OrderStatus";

const NEXT: Record<OrderStatus, readonly OrderStatus[]> = {
    PENDING_PAYMENT: [OrderStatus.CANCELLED],
    PENDING: [OrderStatus.CONFIRMED, OrderStatus.CANCELLED],
    CONFIRMED: [OrderStatus.PROCESSING, OrderStatus.CANCELLED],
    PROCESSING: [OrderStatus.SHIPPED, OrderStatus.CANCELLED],
    SHIPPED: [OrderStatus.DELIVERING],
    DELIVERING: [OrderStatus.DELIVERED],
    DELIVERED: [],
    CANCELLED: [],
    RETURNED: [],
    REFUNDED: [],
};

export function nextOrderStatuses(order: { status: OrderStatus; paymentMethod?: string; paymentStatus?: string }): readonly OrderStatus[] {
    const next = NEXT[order.status] ?? [];
    // VNPay chỉ được tiếp nhận sau khi backend xác nhận tiền; hủy đơn có bước kiểm tra riêng.
    return order.paymentMethod === "VNPAY" && order.paymentStatus !== "PAID"
        ? next.filter(status => status === OrderStatus.CANCELLED)
        : next;
}
