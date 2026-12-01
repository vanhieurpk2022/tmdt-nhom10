package com.nhom10.tmdt.service.report;

import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.model.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** Tiền VND nguyên; phân bổ phần lẻ theo thứ tự dòng để tổng chi tiết luôn bằng tổng đơn. */
public final class RevenueAccounting {
    private RevenueAccounting() {}
    public record Line(OrderItem item, long gross, long discount, long goods, long fee) {
        public long net() { return goods - fee; }
        public Long factoryId() { return item.getProduct().getFactory().getId(); }
    }
    public record RefundLine(Line line, Refund refund, long cash, long goods, long fee) {}
    /** Thu dư/thu muộn được hoàn là dòng tiền ra, không phải giảm doanh thu đơn đã giao. */
    public static List<RefundLine> refunds(Order order, List<Refund> refunds, Double previewRate) {
        if (refunds.isEmpty()) return List.of();
        var lines = lines(order, previewRate);
        var weights = lines.stream().map(Line::goods).toList();
        var feeWeights = lines.stream().map(Line::fee).toList();
        long goods = weights.stream().mapToLong(Long::longValue).sum();
        long fee = feeWeights.stream().mapToLong(Long::longValue).sum();
        long paid = order.getPayableAmountVnd() == null ? money(order.getTotalPrice()) : order.getPayableAmountVnd();
        if (paid == 0) paid = goods + money(order.getShippingFee());
        long consumed = 0, previousGoods = 0, previousFee = 0;
        List<RefundLine> result = new ArrayList<>();
        for (Refund refund : refunds.stream().filter(r -> r.getStatus() == RefundStatus.SUCCEEDED)
                .sorted(Comparator.comparing((Refund r) -> r.getProcessedAt() == null ? r.getCreatedAt() : r.getProcessedAt(), Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Refund::getId, Comparator.nullsLast(Comparator.naturalOrder()))).toList()) {
            long cash = Math.max(0, refund.getAmountVnd() == null ? 0 : refund.getAmountVnd());
            boolean primary = order.getPaidAttemptId() == null || Objects.equals(order.getPaidAttemptId(), refund.getPaymentAttemptId());
            if (primary && recognized(order)) consumed = Math.min(paid, consumed + cash);
            long goodsTarget = paid == 0 ? 0 : BigDecimal.valueOf(goods).multiply(BigDecimal.valueOf(consumed)).divide(BigDecimal.valueOf(paid), 0, RoundingMode.HALF_UP).longValueExact();
            long feeTarget = paid == 0 ? 0 : BigDecimal.valueOf(fee).multiply(BigDecimal.valueOf(consumed)).divide(BigDecimal.valueOf(paid), 0, RoundingMode.HALF_UP).longValueExact();
            var cashShares = allocate(cash, weights);
            var goodsBefore = allocate(previousGoods, weights); var goodsAfter = allocate(goodsTarget, weights);
            var feeBefore = allocate(previousFee, feeWeights); var feeAfter = allocate(feeTarget, feeWeights);
            for (int i=0;i<lines.size();i++) result.add(new RefundLine(lines.get(i), refund, cashShares.get(i), goodsAfter.get(i)-goodsBefore.get(i), feeAfter.get(i)-feeBefore.get(i)));
            previousGoods = goodsTarget; previousFee = feeTarget;
        }
        return result;
    }
    public static long money(Double value) {
        if (value == null) return 0;
        if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("Số tiền không hợp lệ");
        return BigDecimal.valueOf(value).setScale(0, RoundingMode.HALF_UP).longValueExact();
    }
    public static boolean recognized(Order order) {
        boolean delivered = order.getStatus() == OrderStatus.DELIVERED || order.getDeliveredAt() != null;
        boolean paid = order.getPaymentStatus() == PaymentStatus.PAID
                || order.getPaymentMethod() == PaymentMethod.COD && order.getPaymentStatus() == PaymentStatus.PENDING
                || order.getDeliveredAt() != null && (order.getPaymentStatus() == PaymentStatus.REFUNDED
                || order.getPaymentStatus() == PaymentStatus.REFUND_PENDING);
        return delivered && paid;
    }
    public static List<Line> lines(Order order, Double previewRate) {
        List<OrderItem> items = order.getOrderItems() == null ? List.of() : order.getOrderItems();
        List<Long> weights = items.stream().map(i -> Math.multiplyExact(money(i.getUnitPrice()), Math.max(0, i.getQuantity()))).toList();
        long gross = weights.stream().mapToLong(Long::longValue).sum();
        List<Long> discounts = allocate(Math.min(gross, money(order.getDiscountAmount())), weights);
        double rate = previewRate != null ? previewRate : order.getPlatformFeeRate() == null ? 0.08 : order.getPlatformFeeRate();
        if (!Double.isFinite(rate) || rate < 0 || rate > 1) throw new IllegalArgumentException("Phí sàn không hợp lệ");
        List<Long> goods = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) goods.add(weights.get(i) - discounts.get(i));
        long totalFee = BigDecimal.valueOf(goods.stream().mapToLong(Long::longValue).sum())
                .multiply(BigDecimal.valueOf(rate)).setScale(0, RoundingMode.HALF_UP).longValueExact();
        List<Long> fees = allocate(totalFee, goods);
        List<Line> result = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).getProduct() == null || items.get(i).getProduct().getFactory() == null) continue;
            result.add(new Line(items.get(i), weights.get(i), discounts.get(i), goods.get(i), fees.get(i)));
        }
        return result;
    }
    public static List<Long> allocate(long amount, List<Long> weights) {
        long total = weights.stream().mapToLong(Long::longValue).sum();
        List<Long> result = new ArrayList<>();
        long cumulative = 0, allocated = 0;
        for (long weight : weights) {
            cumulative += weight;
            long target = total == 0 ? 0 : BigDecimal.valueOf(amount).multiply(BigDecimal.valueOf(cumulative))
                    .divide(BigDecimal.valueOf(total), 0, RoundingMode.HALF_UP).longValueExact();
            result.add(target - allocated);
            allocated = target;
        }
        return result;
    }
}
