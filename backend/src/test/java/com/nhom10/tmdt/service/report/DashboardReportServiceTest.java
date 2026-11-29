package com.nhom10.tmdt.service.report;

import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.dto.admin.dashboard.ReportOrderLine;
import com.nhom10.tmdt.dto.admin.dashboard.ReportRefund;
import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.repo.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class DashboardReportServiceTest {
    final OrderRepository orders=mock(OrderRepository.class);
    final RefundRepository refunds=mock(RefundRepository.class);
    final SettlementPaymentRepository payments=mock(SettlementPaymentRepository.class);
    final FactoryRepository factories=mock(FactoryRepository.class);
    final DashboardReportService service=new DashboardReportService(orders,refunds,payments,factories);
    final Factory factory=Factory.builder().id(1L).name("A").build();
    final LocalDate from=LocalDate.of(2025,2,1),to=LocalDate.of(2025,2,28);
    Order order;
    @BeforeEach void fixture() {
        var product=Product.builder().id(1L).name("Dầu mẫu").factory(factory).productType(ProductType.NORMAL).build();
        order=Order.builder().id(1L).createdAt(LocalDateTime.of(2025,1,15,12,0)).deliveredAt(LocalDateTime.of(2025,2,1,0,0))
                .status(OrderStatus.DELIVERED).paymentMethod(PaymentMethod.VNPAY).paymentStatus(PaymentStatus.PAID)
                .platformFeeRate(.08).discountAmount(0d).totalPrice(330000d).shippingFee(30000d)
                .orderItems(List.of(OrderItem.builder().id(1L).product(product).quantity(3).unitPrice(100000).build())).build();
        when(orders.findReportLines(any(),any())).thenAnswer(call -> ReportOrderLine.fromOrder(order));
        when(refunds.findReportRefunds(any(),any())).thenReturn(List.of());when(factories.findAll()).thenReturn(List.of(factory));
        when(payments.findAll()).thenReturn(List.of());when(payments.findByFactoryIdOrderByIdDesc(1L)).thenReturn(List.of());
    }
    @Test void recognizesDeliveryInItsOwnPeriodNotOrderCreationAndFillsEmptyDays() {
        var report=service.report(null,from,to,null,"AUTO");
        assertEquals(0,report.current().getOrders());assertEquals(1,report.current().getCompletedOrders());
        assertEquals(300000,report.current().getRevenue());assertEquals(24000,report.current().getPlatformFee());
        assertEquals(28,report.buckets().size());assertEquals(0,report.buckets().getLast().metrics().getRevenue());
        assertEquals(report.current().getRevenue(),report.buckets().stream().mapToLong(b->b.metrics().getRevenue()).sum());
        assertEquals(300000,report.breakdowns().get("productType").stream().mapToLong(s->s.value()).sum());
    }
    @Test void periodFiltersDoNotEraseEarlierDisbursementsFromBalance() {
        when(payments.findAll()).thenReturn(List.of(SettlementPayment.builder().id(1L).factory(factory).amount(100000).disbursedAt(LocalDateTime.of(2025,1,20,12,0)).build()));
        var report=service.report(null,from,to,null,"AUTO");
        assertEquals(0,report.current().getPayouts());assertEquals(100000,report.balances().disbursed());assertEquals(176000,report.balances().pending());
    }
    @Test void refundsAreAdjustmentsInProcessingPeriodAndUnrecognizedCancelledRefundIsCashOnly() {
        var r=Refund.builder().id(1L).order(order).status(RefundStatus.SUCCEEDED).amountVnd(330000L).processedAt(LocalDateTime.of(2025,3,1,0,0)).build();
        when(refunds.findReportRefunds(any(),any())).thenAnswer(call -> List.of(ReportRefund.fromRefund(r)));
        var feb=service.report(null,from,to,null,"AUTO");assertEquals(300000,feb.current().getRevenue());
        var march=service.report(null,LocalDate.of(2025,3,1),LocalDate.of(2025,3,31),null,"AUTO");
        assertEquals(-300000,march.current().getRevenue());assertEquals(-24000,march.current().getPlatformFee());assertEquals(330000,march.current().getCashRefunds());
        order.setDeliveredAt(null);order.setStatus(OrderStatus.CANCELLED);
        assertEquals(0,service.report(null,LocalDate.of(2025,3,1),LocalDate.of(2025,3,31),null,"AUTO").current().getRevenue());
    }
    @Test void detailTotalsAndScopeMatchChartWithoutOtherFactoryLeak() {
        var other=Product.builder().id(2L).name("Khác").factory(Factory.builder().id(2L).name("B").build()).build();
        order.setOrderItems(List.of(order.getOrderItems().getFirst(),OrderItem.builder().id(2L).product(other).quantity(1).unitPrice(700000).build()));
        var report=service.report(1L,from,to,null,"AUTO");
        var details=service.details(1L,from,to,null,"AUTO","revenue",null,null,null,0,20);
        assertEquals(300000,report.current().getRevenue());assertEquals(report.current().getRevenue(),details.totals().getRevenue());
        assertTrue(details.content().stream().allMatch(e->e.factoryId()==1L));
        verify(orders,atLeastOnce()).findReportLines(eq(1L),any());
        verify(refunds,atLeastOnce()).findReportRefunds(eq(1L),any());
    }
    @Test void percentageUsesSameUnitAndNoDataHasNoInventedSlices() {
        order.setCreatedAt(from.atTime(9,0));
        var report=service.report(null,from,to,null,"AUTO");assertEquals(100,report.breakdowns().get("method").getFirst().percentage());
        when(orders.findReportLines(any(),any())).thenReturn(List.of());
        report=service.report(null,from,to,null,"AUTO");assertTrue(report.breakdowns().values().stream().allMatch(List::isEmpty));
    }
    @Test void groupingAndValidationAreSharedAcrossRoles() {
        assertEquals(ReportRange.Grouping.HOUR,ReportRange.of(from,from,"AUTO",to).grouping());
        assertEquals(ReportRange.Grouping.MONTH,ReportRange.of(from,to.plusMonths(2),"AUTO",to.plusMonths(2)).grouping());
        assertEquals(ReportRange.Grouping.YEAR,ReportRange.of(from,to.plusYears(2),"AUTO",to.plusYears(2)).grouping());
        assertEquals(ReportRange.Grouping.MONTH,ReportRange.of(LocalDate.of(2024,1,1),LocalDate.of(2024,12,31),"AUTO",to).grouping());
        assertThrows(Exception.class,()->ReportRange.of(from,to,"garbage",to));
        assertThrows(Exception.class,()->ReportRange.of(to,from,"AUTO",to));
        assertThrows(Exception.class,()->ReportRange.of(from,to.plusDays(1),"AUTO",to));
        assertThrows(Exception.class,()->ReportRange.of(from,to.plusYears(1),"HOUR",to.plusYears(1)));
    }
    @Test void csvExportsAllRowsAndEscapesSpreadsheetFormulas() {
        var source = new ArrayList<Order>();
        for(long i=1;i<=121;i++) source.add(Order.builder().id(i).createdAt(order.getCreatedAt()).deliveredAt(order.getDeliveredAt())
                .status(order.getStatus()).paymentStatus(order.getPaymentStatus()).paymentMethod(order.getPaymentMethod())
                .platformFeeRate(.08).orderItems(order.getOrderItems()).build());
        when(orders.findReportLines(any(),any())).thenAnswer(call -> source.stream().flatMap(order -> ReportOrderLine.fromOrder(order).stream()).toList());
        var csv = service.export(null,from,to,null,"AUTO","revenue",null,null,null);
        assertTrue(csv.startsWith("\uFEFF"));assertEquals(124,csv.lines().count());
        order.getOrderItems().getFirst().getProduct().setName("=SUM(1,1)\nquoted\"name");
        csv = service.export(null,from,to,null,"AUTO","revenue",null,null,null);
        assertTrue(csv.contains("\"'=SUM(1,1)\nquoted\"\"name\""));
    }
}
