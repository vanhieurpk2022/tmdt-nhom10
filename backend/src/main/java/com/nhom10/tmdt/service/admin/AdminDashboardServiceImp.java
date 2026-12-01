package com.nhom10.tmdt.service.admin;
import com.nhom10.tmdt.dto.admin.dashboard.*;
import com.nhom10.tmdt.enums.CancelReason;
import com.nhom10.tmdt.enums.FactoryStatus;
import com.nhom10.tmdt.enums.OrderStatus;
import com.nhom10.tmdt.repo.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED, readOnly = true)
public class AdminDashboardServiceImp implements AdminDashboardService {
    private final com.nhom10.tmdt.service.report.DashboardReportService reports;

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final FactoryRepository factoryRepository;
    private final UserRepository userRepository;
    private final ReviewRepository reviewRepository;
    private final RefundRepository refundRepository;

    private static final String[] PALETTE = {
            "#e11d48", "#3b82f6", "#10b981", "#f59e0b",
            "#8b5cf6", "#06b6d4", "#ec4899", "#84cc16",
            "#f97316", "#64748b"
    };

    @Override
    public AdminDashboardOverviewDto getOverviewStats() {
        var financial = reports.report(null, null, null, "all", "AUTO");
        double validTotalRev = financial.balances().revenue();
        double validDeliveredRev = financial.balances().disbursed();
        double pendingSettlement = financial.balances().pending();

        long totalOrders = orderRepository.count();
        long pendingPayment = orderRepository.countByStatus(OrderStatus.PENDING_PAYMENT);
        long pending = orderRepository.countByStatus(OrderStatus.PENDING);
        long confirmed = orderRepository.countByStatus(OrderStatus.CONFIRMED);
        long processing = orderRepository.countByStatus(OrderStatus.PROCESSING);
        long shipped = orderRepository.countByStatus(OrderStatus.SHIPPED);
        long delivering = orderRepository.countByStatus(OrderStatus.DELIVERING);
        long delivered = orderRepository.countByStatus(OrderStatus.DELIVERED);
        long cancelled = orderRepository.countByStatus(OrderStatus.CANCELLED);

        long pendingOrders = pendingPayment + pending;
        long processingOrders = confirmed + processing;
        long shippingOrders = shipped + delivering;

        double deliverySuccessRate = totalOrders == 0 ? 0.0 :
                Math.round(((double) delivered / totalOrders * 100.0) * 10.0) / 10.0;
        double cancellationRate = totalOrders == 0 ? 0.0 :
                Math.round(((double) cancelled / totalOrders * 100.0) * 10.0) / 10.0;

        long activeWorkshops = factoryRepository.countByFactoryStatus(FactoryStatus.ACTIVE);
        long pendingWorkshops = factoryRepository.countByFactoryStatus(FactoryStatus.PENDING);
        long totalCustomers = userRepository.count();
        long totalProducts = productRepository.count();

        Double avgRating = reviewRepository.findPlatformAverageRating();
        double validAvgRating = avgRating != null ? Math.round(avgRating * 10.0) / 10.0 : 0;
        long totalReviews = reviewRepository.count();
        long openDisputes = refundRepository.countOpenPlatformRefunds();

        return AdminDashboardOverviewDto.builder()
                .totalRevenue(validTotalRev)
                .settledRevenue(validDeliveredRev)
                .pendingSettlementRevenue(pendingSettlement)
                .actualPlatformRevenue(financial.balances().platformFee())
                .totalDeliveredGross(financial.balances().revenue())
                .totalOrders(totalOrders)
                .pendingOrders(pendingOrders)
                .processingOrders(processingOrders)
                .shippingOrders(shippingOrders)
                .deliveredOrders(delivered)
                .cancelledOrders(cancelled)
                .deliverySuccessRate(deliverySuccessRate)
                .cancellationRate(cancellationRate)
                .activeWorkshops(activeWorkshops)
                .pendingWorkshops(pendingWorkshops)
                .totalCustomers(totalCustomers)
                .totalProducts(totalProducts)
                .averageRating(validAvgRating)
                .totalReviews(totalReviews)
                .openDisputes(openDisputes)
                .build();
    }

    @Override
    public AdminBarChartResponseDto getBarChartStats(LocalDate from, LocalDate to, String period, String groupBy) {
        var report = reports.report(null, from, to, period, groupBy);
        return AdminBarChartResponseDto.builder().fromDate(report.from()).toDate(report.to())
                .groupBy(report.groupBy()).totalPeriodRevenue(report.current().getRevenue())
                .totalPeriodOrders(report.current().getOrders()).totalPeriodQuantity(report.current().getQuantity())
                .items(report.buckets().stream().map(bucket -> AdminBarChartItemDto.builder()
                        .date(bucket.key()).label(bucket.label()).revenue(bucket.metrics().getRevenue())
                        .orderCount(bucket.metrics().getOrders()).completedOrders(bucket.metrics().getCompletedOrders())
                        .cancelledOrders(bucket.metrics().getCancelledOrders()).totalQuantity(bucket.metrics().getQuantity())
                        .normalRevenue(bucket.metrics().getNormalRevenue()).customRevenue(bucket.metrics().getCustomRevenue()).build()).toList()).build();
    }

    @Override
    public AdminPieChartDataDto getPieChartStats() {
        var report = reports.report(null, null, null, "all", "AUTO");
        return AdminPieChartDataDto.builder().orderStatusDistribution(pieSlices(report,"status",false))
                .categoryDistribution(pieSlices(report,"category",true)).productTypeDistribution(pieSlices(report,"productType",true))
                .cancelReasonDistribution(pieSlices(report,"cancelReason",false)).paymentMethodDistribution(pieSlices(report,"method",false))
                .topWorkshopsDistribution(pieSlices(report,"factory",true)).build();
    }

    @Override
    public AdminDashboardFullResponseDto getFullDashboard(LocalDate from, LocalDate to, String period, String groupBy) {
        return AdminDashboardFullResponseDto.builder().overview(getOverviewStats())
                .barChart(getBarChartStats(from,to,period,groupBy)).pieCharts(getPieChartStats()).build();
    }

    private List<AdminPieSliceDto> pieSlices(DashboardReport report, String dimension, boolean money) {
        return report.breakdowns().getOrDefault(dimension,List.of()).stream().map(slice -> {
            String label = slice.label();
            String color = PALETTE[Math.floorMod(slice.key().hashCode(),PALETTE.length)];
            if (dimension.equals("status")) {
                label = getOrderStatusLabel(OrderStatus.valueOf(slice.key()));
                color = getOrderStatusColor(OrderStatus.valueOf(slice.key()));
            } else if (dimension.equals("cancelReason") && !slice.key().equals("UNSPECIFIED")) {
                label = getCancelReasonLabel(CancelReason.valueOf(slice.key()));
                color = getCancelReasonColor(CancelReason.valueOf(slice.key()));
            }
            return AdminPieSliceDto.builder().key(slice.key()).label(label).color(color).percentage(slice.percentage())
                    .count(money?slice.count():slice.value()).amount(money?(double)slice.value():0.0).build();
        }).toList();
    }

    private String getOrderStatusLabel(OrderStatus st) {
        return switch (st) {
            case PENDING_PAYMENT -> "Chờ thanh toán";
            case PENDING -> "Chờ xác nhận";
            case CONFIRMED -> "Đã xác nhận";
            case PROCESSING -> "Đang gia công / Đóng gói";
            case SHIPPED -> "Đã giao cho vận chuyển";
            case DELIVERING -> "Đang giao hàng";
            case DELIVERED -> "Giao thành công";
            case CANCELLED -> "Đã hủy";
            case RETURNED -> "Đã hoàn trả";
            case REFUNDED -> "Đã hoàn tiền";
        };
    }

    private String getOrderStatusColor(OrderStatus st) {
        return switch (st) {
            case PENDING_PAYMENT -> "#94a3b8"; 
            case PENDING -> "#f59e0b";        
            case CONFIRMED -> "#06b6d4";     
            case PROCESSING -> "#8b5cf6";     
            case SHIPPED -> "#3b82f6";      
            case DELIVERING -> "#0284c7";     
            case DELIVERED -> "#10b981";      
            case CANCELLED -> "#ef4444";     
            case RETURNED -> "#f97316";      
            case REFUNDED -> "#64748b";      
        };
    }

    private String getCancelReasonLabel(CancelReason r) {
        return switch (r) {
            case CUSTOMER_CHANGED_MIND -> "Khách đổi ý / Thay đổi mùi hương";
            case OUT_OF_STOCK -> "Hết nguyên liệu / Tinh dầu gốc";
            case DELIVERY_TIME_CONFLICT -> "Không thống nhất thời gian giao";
            case FACTORY_CONFIRM_LATE -> "Xưởng xác nhận quá hạn 24h";
            case CHANGE_ITEMS -> "Thay đổi sản phẩm hoặc số lượng";
            case CHANGE_ADDRESS -> "Thay đổi địa chỉ nhận hàng";
            case CHANGE_PAYMENT_METHOD -> "Thay đổi phương thức thanh toán";
            case DUPLICATE_ORDER -> "Đặt trùng đơn hàng";
            case OTHER -> "Lý do khác";
        };
    }

    private String getCancelReasonColor(CancelReason r) {
        return switch (r) {
            case CUSTOMER_CHANGED_MIND -> "#06b6d4"; 
            case OUT_OF_STOCK -> "#e11d48";          
            case DELIVERY_TIME_CONFLICT -> "#f59e0b"; 
            case FACTORY_CONFIRM_LATE -> "#64748b";  
            case CHANGE_ITEMS -> "#8b5cf6";
            case CHANGE_ADDRESS -> "#10b981";
            case CHANGE_PAYMENT_METHOD -> "#3b82f6";
            case DUPLICATE_ORDER -> "#f97316";
            case OTHER -> "#94a3b8";
        };
    }
}
