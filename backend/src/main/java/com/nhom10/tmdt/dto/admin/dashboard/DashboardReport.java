package com.nhom10.tmdt.dto.admin.dashboard;

import java.time.*;
import java.util.*;
import lombok.Data;

public record DashboardReport(LocalDate from, LocalDate to, LocalDate previousFrom, LocalDate previousTo,
        String groupBy, String timezone, LocalDateTime generatedAt, Metrics current, Metrics previous,
        Balances balances, List<Bucket> buckets, Map<String,List<Slice>> breakdowns,
        List<Option> factories, List<String> warnings) {
    @Data public static class Metrics {
        private long grossSales, refunds, revenue, platformFee, netRevenue, discounts, quantity,
                orders, completedOrders, cancelledOrders, payouts, cashRefunds, normalRevenue, customRevenue;
    }
    public record Balances(LocalDate asOf, long revenue, long platformFee, long netRevenue,
            long disbursed, long pending, long recoverable) {}
    public record Bucket(String key, String label, LocalDate from, LocalDate to, Metrics metrics) {}
    public record Slice(String key, String label, long value, double percentage, long count) {}
    public record Option(Long id, String name) {}
    public record Entry(String id, Long orderId, String code, LocalDateTime time, String event,
            String status, String method, Long factoryId, String factory, Long productId, String product, String cancelReason,
            String categoryKey, String category, String productType, long grossSales, long refunds,
            long revenue, long platformFee, long netRevenue, long discounts, long quantity,
            long payouts, long cashRefunds) {}
    public record Details(List<Entry> content, int page, int size, long totalElements, int totalPages, Metrics totals) {}
}
