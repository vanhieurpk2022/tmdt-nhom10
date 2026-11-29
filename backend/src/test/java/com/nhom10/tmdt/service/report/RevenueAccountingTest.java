package com.nhom10.tmdt.service.report;

import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.model.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class RevenueAccountingTest {
    private Order order() {
        var a = Factory.builder().id(1L).name("A").build();
        var b = Factory.builder().id(2L).name("B").build();
        return Order.builder().id(1L).status(OrderStatus.DELIVERED).paymentStatus(PaymentStatus.PAID)
                .paymentMethod(PaymentMethod.VNPAY).platformFeeRate(.08).discountAmount(100001d)
                .shippingFee(30000d).totalPrice(929999d).payableAmountVnd(929999L).paidAttemptId(10L)
                .deliveredAt(LocalDateTime.of(2025,1,2,0,0))
                .orderItems(List.of(OrderItem.builder().id(1L).product(Product.builder().id(1L).factory(a).build()).unitPrice(100000).quantity(3).build(),
                        OrderItem.builder().id(2L).product(Product.builder().id(2L).factory(b).build()).unitPrice(700000).quantity(1).build())).build();
    }
    @Test void splitsMultiFactoryDiscountAndFeeWithoutShippingOrDuplicatingGrandTotal() {
        var rows = RevenueAccounting.lines(order(),null);
        assertEquals(1000000,rows.stream().mapToLong(RevenueAccounting.Line::gross).sum());
        assertEquals(100001,rows.stream().mapToLong(RevenueAccounting.Line::discount).sum());
        assertEquals(899999,rows.stream().mapToLong(RevenueAccounting.Line::goods).sum());
        assertEquals(72000,rows.stream().mapToLong(RevenueAccounting.Line::fee).sum());
        assertEquals(270000,rows.getFirst().goods()); assertEquals(629999,rows.getLast().goods());
    }
    @Test void feeSnapshotIsUsedAndPreviewDoesNotMutateIt() {
        var o=order(); o.setPlatformFeeRate(.05);
        assertEquals(45000,RevenueAccounting.lines(o,null).stream().mapToLong(RevenueAccounting.Line::fee).sum());
        assertEquals(90000,RevenueAccounting.lines(o,.10).stream().mapToLong(RevenueAccounting.Line::fee).sum());
        assertEquals(.05,o.getPlatformFeeRate());
    }
    @Test void pendingCancelledAndUnpaidVnpayDoNotRecognizeRevenue() {
        var o=order();o.setDeliveredAt(null);
        for(var status:List.of(OrderStatus.PENDING,OrderStatus.PENDING_PAYMENT,OrderStatus.CANCELLED,OrderStatus.PROCESSING)) {
            o.setStatus(status); assertFalse(RevenueAccounting.recognized(o));
        }
        o.setStatus(OrderStatus.DELIVERED);o.setPaymentStatus(PaymentStatus.PENDING);
        assertFalse(RevenueAccounting.recognized(o));
        o.setPaymentMethod(PaymentMethod.COD);assertTrue(RevenueAccounting.recognized(o));
    }
    @Test void fullPrimaryRefundReversesGoodsAndFeeButLateDuplicateRefundDoesNot() {
        var o=order();
        var refund=Refund.builder().id(1L).status(RefundStatus.SUCCEEDED).amountVnd(929999L).paymentAttemptId(10L).processedAt(LocalDateTime.of(2025,2,1,0,0)).build();
        var rows=RevenueAccounting.refunds(o,List.of(refund),null);
        assertEquals(899999,rows.stream().mapToLong(RevenueAccounting.RefundLine::goods).sum());
        assertEquals(72000,rows.stream().mapToLong(RevenueAccounting.RefundLine::fee).sum());
        assertEquals(929999,rows.stream().mapToLong(RevenueAccounting.RefundLine::cash).sum());
        refund.setPaymentAttemptId(11L);
        rows=RevenueAccounting.refunds(o,List.of(refund),null);
        assertEquals(0,rows.stream().mapToLong(RevenueAccounting.RefundLine::goods).sum());
        assertEquals(929999,rows.stream().mapToLong(RevenueAccounting.RefundLine::cash).sum());
    }
    @Test void unfinishedRefundDoesNotReduceRevenueAndSplitRefundNeverExceedsOriginal() {
        var o=order();var refund=Refund.builder().id(1L).paymentAttemptId(10L).status(RefundStatus.PROCESSING).amountVnd(600000L).processedAt(LocalDateTime.of(2025,2,1,0,0)).build();
        assertTrue(RevenueAccounting.refunds(o,List.of(refund),null).isEmpty());
        refund.setStatus(RefundStatus.SUCCEEDED);
        var other=Refund.builder().id(2L).paymentAttemptId(10L).status(RefundStatus.SUCCEEDED).amountVnd(600000L).processedAt(LocalDateTime.of(2025,2,2,0,0)).build();
        var rows=RevenueAccounting.refunds(o,List.of(refund,other),null);
        assertEquals(899999,rows.stream().mapToLong(RevenueAccounting.RefundLine::goods).sum());
        assertEquals(72000,rows.stream().mapToLong(RevenueAccounting.RefundLine::fee).sum());
    }
    @Test void roundingAllocatesEveryDongExactly() {
        for(long amount=0;amount<100;amount++) assertEquals(amount,RevenueAccounting.allocate(amount,List.of(1L,1L,1L)).stream().mapToLong(Long::longValue).sum());
        assertThrows(IllegalArgumentException.class,()->RevenueAccounting.money(Double.NaN));
    }
}
