package com.nhom10.tmdt.service.order;

import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.model.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.web.server.ResponseStatusException;
import java.time.Clock;
import static org.junit.jupiter.api.Assertions.*;

class OrderStatusTest {
    private final OrderCancellationService service = new OrderCancellationService(null, null, null, null, null, Clock.systemUTC(), null, null);
    @Test void deliveringCodBecomesPaidWhenDelivered() {
        var order = Order.builder().status(OrderStatus.DELIVERING).paymentMethod(PaymentMethod.COD)
                .paymentStatus(PaymentStatus.PENDING).checkoutFingerprint("test").build();
        service.updateStatus(order, OrderStatus.DELIVERED, null, null, "factory");
        assertEquals(PaymentStatus.PAID, order.getPaymentStatus());
        assertNotNull(order.getDeliveredAt());
    }
    @Test void unpaidVnpayCannotBeDelivered() {
        var order = Order.builder().status(OrderStatus.DELIVERING).paymentMethod(PaymentMethod.VNPAY)
                .paymentStatus(PaymentStatus.PENDING).checkoutFingerprint("test").build();
        assertThrows(ResponseStatusException.class, () -> service.updateStatus(order, OrderStatus.DELIVERED, null, null, "factory"));
    }

    @ParameterizedTest
    @CsvSource({"PENDING,DELIVERED", "PENDING,PROCESSING", "CONFIRMED,SHIPPED", "PROCESSING,DELIVERED",
            "SHIPPED,CONFIRMED", "DELIVERING,PENDING", "DELIVERED,PROCESSING", "CANCELLED,PENDING",
            "RETURNED,DELIVERED", "REFUNDED,CONFIRMED", "PENDING_PAYMENT,CONFIRMED", "PENDING,REFUNDED"})
    void rejectsSkippedBackwardAndTerminalTransitionsIncludingLegacyOrders(OrderStatus current, OrderStatus target) {
        var order = Order.builder().status(current).paymentMethod(PaymentMethod.COD).paymentStatus(PaymentStatus.PENDING).build();
        var error = assertThrows(ResponseStatusException.class, () -> service.updateStatus(order,target,null,null,"factory"));
        assertEquals(409,error.getStatusCode().value());
        assertEquals(current,order.getStatus());
        assertEquals(PaymentStatus.PENDING,order.getPaymentStatus());
        assertNull(order.getDeliveredAt());
    }

    @ParameterizedTest
    @EnumSource(PaymentMethod.class)
    void followsEveryFulfilmentStepAndRecordsCompletionOnce(PaymentMethod method) {
        var order = Order.builder().status(OrderStatus.PENDING).paymentMethod(method)
                .paymentStatus(method == PaymentMethod.VNPAY ? PaymentStatus.PAID : PaymentStatus.PENDING).build();
        for (var status : new OrderStatus[]{OrderStatus.CONFIRMED,OrderStatus.PROCESSING,OrderStatus.SHIPPED,OrderStatus.DELIVERING,OrderStatus.DELIVERED}) {
            service.updateStatus(order,status,null,null,"factory");
            assertEquals(status,order.getStatus());
        }
        var completedAt = order.getDeliveredAt();
        service.updateStatus(order,OrderStatus.DELIVERED,null,null,"factory");
        assertEquals(completedAt,order.getDeliveredAt());
        assertEquals(PaymentStatus.PAID,order.getPaymentStatus());
    }

    @Test void requiresAStatusAndDoesNotAdvanceRestoredStock() {
        var order = Order.builder().status(OrderStatus.PENDING).paymentMethod(PaymentMethod.COD)
                .stockRestoredAt(java.time.Instant.now()).build();
        assertThrows(ResponseStatusException.class, () -> service.updateStatus(order,null,null,null,"factory"));
        assertThrows(ResponseStatusException.class, () -> service.updateStatus(order,OrderStatus.CONFIRMED,null,null,"factory"));
        assertEquals(OrderStatus.PENDING,order.getStatus());
    }
}
