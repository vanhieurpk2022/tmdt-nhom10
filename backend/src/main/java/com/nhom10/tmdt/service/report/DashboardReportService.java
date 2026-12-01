package com.nhom10.tmdt.service.report;

import com.nhom10.tmdt.dto.admin.dashboard.DashboardReport;
import com.nhom10.tmdt.dto.admin.dashboard.DashboardReport.*;
import com.nhom10.tmdt.dto.admin.dashboard.ReportOrderLine;
import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.repo.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.time.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service @RequiredArgsConstructor @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class DashboardReportService {
    private final OrderRepository orders;
    private final RefundRepository refunds;
    private final SettlementPaymentRepository payments;
    private final FactoryRepository factories;

    record Data(ReportRange range, List<Entry> entries, List<Option> factories, List<String> warnings) {}

    public DashboardReport report(Long factoryId, LocalDate from, LocalDate to, String period, String groupBy) {
        Data data = load(factoryId, from, to, period, groupBy);
        var range = data.range(); var previous = range.previous();
        var currentRows = data.entries().stream().filter(e -> range.contains(e.time())).toList();
        var previousRows = data.entries().stream().filter(e -> previous.contains(e.time())).toList();
        List<Bucket> buckets = new ArrayList<>();
        Map<String,List<Entry>> byBucket = currentRows.stream().collect(Collectors.groupingBy(e -> range.key(e.time())));
        for (LocalDateTime time=range.start(range.from().atStartOfDay()); !time.toLocalDate().isAfter(range.to()); time=range.next(time)) {
            LocalDate end = range.grouping() == ReportRange.Grouping.HOUR ? time.toLocalDate() : range.next(time).toLocalDate().minusDays(1);
            buckets.add(new Bucket(range.key(time), range.label(time), time.toLocalDate().isBefore(range.from()) ? range.from() : time.toLocalDate(),
                    end.isAfter(range.to()) ? range.to() : end, metrics(byBucket.getOrDefault(range.key(time), List.of()))));
        }
        Map<String,List<Slice>> breakdowns = new LinkedHashMap<>();
        breakdowns.put("status", slices(currentRows, e -> e.event().equals("ORDER"), Entry::status, Entry::status, false));
        breakdowns.put("method", slices(currentRows, e -> e.event().equals("ORDER"), Entry::method, Entry::method, false));
        breakdowns.put("cancelReason", slices(currentRows, e -> e.event().equals("ORDER") && e.status().equals("CANCELLED"), Entry::cancelReason, Entry::cancelReason, false));
        for (String dimension : List.of("category", "productType", "factory", "product")) {
            breakdowns.put(dimension, slices(currentRows, e -> e.event().equals("REVENUE"),
                    e -> dimensionKey(e, dimension), e -> dimensionLabel(e, dimension), true));
        }
        return new DashboardReport(range.from(),range.to(),previous.from(),previous.to(),range.grouping().name(),ReportRange.ZONE.getId(),
                LocalDateTime.now(ReportRange.ZONE),metrics(currentRows),metrics(previousRows),balances(data.entries(),range.to()),
                buckets,breakdowns,data.factories(),data.warnings());
    }

    public Details details(Long factoryId, LocalDate from, LocalDate to, String period, String groupBy,
            String metric, String dimension, String key, String bucket, int page, int size) {
        if (page < 0 || size < 1 || size > 100) throw bad("Phân trang không hợp lệ");
        Data data = load(factoryId,from,to,period,groupBy);
        var rows = selected(data,metric,dimension,key,bucket);
        long offset = (long) page*size;
        return new Details(offset>=rows.size()?List.of():rows.subList((int)offset,(int)Math.min(offset+size,rows.size())),page,size,rows.size(),
                (rows.size()+size-1)/size,metrics(rows,"orders".equals(metric)));
    }

    private List<Entry> selected(Data data,String metric,String dimension,String key,String bucket) {
        if (!Set.of("all","revenue","orders","quantity","platformFee","netRevenue","cashRefunds","payouts").contains(metric)) throw bad("Chỉ số không hợp lệ");
        if (dimension != null && !Set.of("status","method","category","productType","factory","product","cancelReason").contains(dimension)) throw bad("Bộ lọc không hợp lệ");
        return data.entries().stream().filter(e -> data.range().contains(e.time()))
                .filter(e -> bucket == null || data.range().key(e.time()).equals(bucket))
                .filter(e -> dimension == null || Objects.equals(dimensionKey(e,dimension),key))
                .filter(e -> switch(metric) {
                    case "orders" -> e.event().equals("ORDER");
                    case "quantity" -> e.event().equals("REVENUE");
                    case "revenue","platformFee","netRevenue" -> e.event().equals("REVENUE") || e.event().equals("REFUND");
                    case "cashRefunds" -> e.event().equals("REFUND");
                    case "payouts" -> e.event().equals("PAYOUT"); default -> true;
                }).sorted(Comparator.comparing(Entry::time).reversed().thenComparing(Entry::id)).toList();
    }

    /** Xuất cùng một snapshot trong giao dịch đọc; không lặp truy vấn theo từng trang. */
    public String export(Long factoryId, LocalDate from, LocalDate to, String period, String groupBy,
            String metric,String dimension,String key,String bucket) {
        Data data=load(factoryId,from,to,period,groupBy);
        var rows=selected(data,metric,dimension,key,bucket);
        StringBuilder csv=new StringBuilder("\uFEFF");
        csvRow(csv,"Từ ngày",data.range().from(),"Đến ngày",data.range().to(),"Múi giờ",ReportRange.ZONE.getId());
        csvRow(csv,"Mã","Ngày ghi nhận","Nghiệp vụ","Xưởng","Sản phẩm","Tiền hàng hoàn tất","Điều chỉnh hoàn","Tiền hàng sau hoàn","Phí sàn","Xưởng hưởng","Số chai","Hoàn khách","Giải ngân");
        for(var e:rows) csvRow(csv,e.code(),e.time(),eventLabel(e.event()),e.factory(),e.product(),e.grossSales(),e.refunds(),e.revenue(),e.platformFee(),e.netRevenue(),e.quantity(),e.cashRefunds(),e.payouts());
        var total=metrics(rows,"orders".equals(metric));
        csvRow(csv,"TỔNG","","","","",total.getGrossSales(),total.getRefunds(),total.getRevenue(),total.getPlatformFee(),total.getNetRevenue(),total.getQuantity(),total.getCashRefunds(),total.getPayouts());
        return csv.toString();
    }
    private void csvRow(StringBuilder csv,Object... values) {
        csv.append(Arrays.stream(values).map(value -> {
            String text=value==null?"":value.toString();
            if(value instanceof String && !text.isEmpty() && "=+-@\t\r\n".indexOf(text.charAt(0))>=0) text="'"+text;
            return "\""+text.replace("\"","\"\"")+"\"";
        }).collect(Collectors.joining(","))).append("\r\n");
    }
    private String eventLabel(String event) { return switch(event) {
        case "ORDER" -> "Đặt hàng"; case "REVENUE" -> "Hoàn tất"; case "REFUND" -> "Hoàn tiền"; default -> "Giải ngân";
    }; }

    public List<com.nhom10.tmdt.dto.factory.FactoryChartOrderResponse> completedOrders(Long factoryId,LocalDate from,LocalDate to) {
        Data data=load(factoryId,from,to,from==null?"all":null,"AUTO");
        return data.entries().stream().filter(e -> e.event().equals("REVENUE") && data.range().contains(e.time()))
                .collect(Collectors.groupingBy(Entry::orderId)).values().stream().map(rows -> {
                    var first=rows.getFirst();var total=metrics(rows);
                    return new com.nhom10.tmdt.dto.factory.FactoryChartOrderResponse(first.orderId(),first.time().toString(),Math.toIntExact(total.getQuantity()),total.getRevenue(),OrderStatus.valueOf(first.status()));
                }).sorted(Comparator.comparing(com.nhom10.tmdt.dto.factory.FactoryChartOrderResponse::time)).toList();
    }

    private Data load(Long factoryId, LocalDate from, LocalDate to, String period, String groupBy) {
        LocalDate today=LocalDate.now(ReportRange.ZONE);
        if ((from==null)!=(to==null)) throw bad("Chọn đủ ngày bắt đầu và kết thúc");
        if (from != null) ReportRange.of(from, to, groupBy, today);
        if (to==null) to=today;
        // Không nạp hàng trăm nghìn dòng JDBC và toàn bộ đồ thị đơn hàng cùng lúc.
        // Các khoản hoàn ít hơn nhiều; gắn vào đúng đơn khi xử lý từng lô.
        var refundMap=refunds.findReportRefunds(factoryId,to.atTime(LocalTime.MAX)).stream()
                .collect(Collectors.groupingBy(com.nhom10.tmdt.dto.admin.dashboard.ReportRefund::orderId));
        List<Entry> events=new ArrayList<>(); int missingDates=0; boolean missingFee=false;
        LocalDate firstDate=null;
        long afterId=0;
        while (true) {
            var ids=orders.findReportOrderIds(factoryId,to.atTime(LocalTime.MAX),afterId,PageRequest.of(0,500));
            if (ids.isEmpty()) break;
            var batch=ReportOrderLine.toOrders(orders.findReportLines(ids));
            for (Order order:batch.values()) {
                if (order.getCreatedAt()!=null && (firstDate==null || order.getCreatedAt().toLocalDate().isBefore(firstDate))) firstDate=order.getCreatedAt().toLocalDate();
                missingFee|=order.getPlatformFeeRate()==null;
                var orderRefunds=refundMap.getOrDefault(order.getId(),List.of()).stream().map(row -> row.toRefund(order)).toList();
                missingDates+=addOrderEvents(events,order,orderRefunds,factoryId);
            }
            afterId=ids.getLast();
        }
        if (from==null) from=switch(period==null?"30days":period) {
            case "all" -> firstDate==null?today.minusDays(6):firstDate;
            case "today" -> today; case "7days" -> today.minusDays(6); case "30days" -> today.minusDays(29);
            case "90days" -> today.minusDays(89); case "6months" -> today.minusMonths(6).plusDays(1);
            case "1year", "year" -> today.minusYears(1).plusDays(1); default -> throw bad("Khoảng thời gian không hợp lệ");
        };
        ReportRange range=ReportRange.of(from,to,groupBy,today);
        var paid=factoryId==null?payments.findAll():payments.findByFactoryIdOrderByIdDesc(factoryId);
        for(var payment:paid) if(payment.getDisbursedAt()!=null && payment.getFactory()!=null) events.add(new Entry("PAYOUT-"+payment.getId(),null,"GN-"+payment.getId(),
                payment.getDisbursedAt(),"PAYOUT","RECORDED","BANK",payment.getFactory().getId(),payment.getFactory().getName(),null,"Biên nhận giải ngân","","","","",0,0,0,0,0,0,0,payment.getAmount(),0));
        var warnings=new ArrayList<String>();
        if(missingDates>0) warnings.add(missingDates+" đơn/bản ghi cũ thiếu ngày hoàn tất hoặc ngày xử lý; đơn hoàn tất thiếu ngày dùng ngày đặt làm mốc tạm.");
        if(missingFee) warnings.add("Đơn cũ chưa có mức phí lưu riêng đang dùng mức phí lịch sử 8%.");
        return new Data(range,events,factoryId==null?factories.findAll().stream().map(f -> new Option(f.getId(),f.getName())).toList():List.of(),warnings);
    }

    private int addOrderEvents(List<Entry> events,Order order,List<Refund> orderRefunds,Long factoryId) {
            int missingDates=0;
            var allLines=RevenueAccounting.lines(order,null);
            var lines=allLines.stream().filter(l -> factoryId==null || factoryId.equals(l.factoryId())).toList();
            if (lines.isEmpty()) return 0;
            var first=lines.getFirst(); String method=order.getPaymentMethod()==null?"OTHER":order.getPaymentMethod().name();
            String status=order.getStatus()==null?"UNKNOWN":order.getStatus().name();
            // Dòng ORDER mang giá trị đơn để hiển thị khi xem chi tiết; metrics() bỏ qua tiền của ORDER nên không cộng đôi.
            if (order.getCreatedAt()!=null) events.add(entry(order,first,order.getCreatedAt(),"ORDER",status,method,
                    lines.stream().mapToLong(RevenueAccounting.Line::goods).sum(),0,lines.stream().mapToLong(RevenueAccounting.Line::fee).sum(),0,0,0,0));
            if (RevenueAccounting.recognized(order)) {
                LocalDateTime time=order.getDeliveredAt();
                if (time==null) { time=order.getCreatedAt(); missingDates++; }
                else time=utcToBusiness(time);
                if (time!=null) for(var line:lines) events.add(entry(order,line,time,"REVENUE",status,method,line.goods(),0,line.fee(),line.discount(),line.item().getQuantity(),0,0));
            }
            for(var refund:RevenueAccounting.refunds(order,orderRefunds,null)) {
                if (factoryId!=null&&!factoryId.equals(refund.line().factoryId())) continue;
                var time=refund.refund().getProcessedAt()==null?refund.refund().getCreatedAt():refund.refund().getProcessedAt();
                if(time==null) { missingDates++; continue; }
                events.add(entry(order,refund.line(),utcToBusiness(time),"REFUND",status,method,0,refund.goods(),-refund.fee(),0,0,0,refund.cash()));
            }
            return missingDates;
    }
    private Entry entry(Order order, RevenueAccounting.Line line, LocalDateTime time, String event,String status,String method,
            long gross,long refunded,long fee,long discount,long quantity,long paid,long cash) {
        Product product=line.item().getProduct();
        return new Entry(event+"-"+order.getId()+"-"+line.item().getId()+"-"+time,order.getId(),"#ORD-"+order.getId(),time,event,status,method,
                line.factoryId(),product.getFactory().getName(),product.getId(),product.getName(),order.getCancelReason()==null?"UNSPECIFIED":order.getCancelReason().name(),product.getCategory()==null?"OTHER":String.valueOf(product.getCategory().getId()),
                product.getCategory()==null?"Chưa phân loại":product.getCategory().getName(),product.getProductType()==null?"NORMAL":product.getProductType().name(),
                gross,refunded,gross-refunded,fee,gross-refunded-fee,discount,quantity,paid,cash);
    }
    public static Metrics metrics(List<Entry> rows) { return metrics(rows,false); }
    /** includeOrderMoney=true chỉ dùng cho tổng của danh sách chi tiết "đơn phát sinh". */
    public static Metrics metrics(List<Entry> rows, boolean includeOrderMoney) {
        Metrics m=new Metrics(); Set<Long> orders=new HashSet<>(),completed=new HashSet<>(),cancelled=new HashSet<>();
        for(var e:rows) {
            if(e.event().equals("ORDER") && !includeOrderMoney) {
                orders.add(e.orderId()); if(e.status().equals("CANCELLED")) cancelled.add(e.orderId()); continue;
            }
            m.setGrossSales(m.getGrossSales()+e.grossSales()); m.setRefunds(m.getRefunds()+e.refunds());
            m.setRevenue(m.getRevenue()+e.revenue()); m.setPlatformFee(m.getPlatformFee()+e.platformFee()); m.setNetRevenue(m.getNetRevenue()+e.netRevenue());
            m.setDiscounts(m.getDiscounts()+e.discounts()); m.setQuantity(m.getQuantity()+e.quantity()); m.setPayouts(m.getPayouts()+e.payouts()); m.setCashRefunds(m.getCashRefunds()+e.cashRefunds());
            if (e.productType().equals("CUSTOM")) m.setCustomRevenue(m.getCustomRevenue()+e.revenue());
            else m.setNormalRevenue(m.getNormalRevenue()+e.revenue());
            if(e.event().equals("ORDER")) { orders.add(e.orderId()); if(e.status().equals("CANCELLED")) cancelled.add(e.orderId()); }
            if(e.event().equals("REVENUE")) completed.add(e.orderId());
        }
        m.setOrders(orders.size()); m.setCompletedOrders(completed.size()); m.setCancelledOrders(cancelled.size()); return m;
    }
    private Balances balances(List<Entry> entries,LocalDate to) {
        var rows=entries.stream().filter(e -> !e.time().toLocalDate().isAfter(to)).toList(); var total=metrics(rows);
        var byFactory=rows.stream().collect(Collectors.groupingBy(Entry::factoryId)); long pending=0,recoverable=0;
        for(var group:byFactory.values()) { var m=metrics(group); long remaining=m.getNetRevenue()-m.getPayouts(); pending+=Math.max(0,remaining);recoverable+=Math.max(0,-remaining); }
        return new Balances(to,total.getRevenue(),total.getPlatformFee(),total.getNetRevenue(),total.getPayouts(),pending,recoverable);
    }
    private List<Slice> slices(List<Entry> entries,java.util.function.Predicate<Entry> filter,Function<Entry,String> key,Function<Entry,String> label,boolean money) {
        var groups=entries.stream().filter(filter).collect(Collectors.groupingBy(key)); long total=money?entries.stream().filter(filter).mapToLong(Entry::grossSales).sum():entries.stream().filter(filter).count();
        List<Slice> result=new ArrayList<>();
        for(var group:groups.entrySet()) { var rows=group.getValue(); long value=money?rows.stream().mapToLong(Entry::grossSales).sum():rows.size(); if(value<=0)continue;
            result.add(new Slice(group.getKey(),label.apply(rows.getFirst()),value,total==0?0:Math.round(value*1000.0/total)/10.0,rows.stream().map(Entry::orderId).distinct().count())); }
        result.sort(Comparator.comparingLong(Slice::value).reversed().thenComparing(Slice::key));return result;
    }
    private String dimensionKey(Entry e,String dimension) { return switch(dimension) {
        case "status" -> e.status(); case "method" -> e.method(); case "category" -> e.categoryKey();
        case "productType" -> e.productType(); case "factory" -> String.valueOf(e.factoryId()); case "product" -> String.valueOf(e.productId()); case "cancelReason" -> e.cancelReason(); default -> "";
    }; }
    private String dimensionLabel(Entry e,String dimension) { return switch(dimension) {
        case "category" -> e.category(); case "factory" -> e.factory(); case "product" -> e.product(); case "productType" -> e.productType().equals("CUSTOM")?"Phối hương":"Sản phẩm tiêu chuẩn"; default -> dimensionKey(e,dimension);
    }; }
    private LocalDateTime utcToBusiness(LocalDateTime time) { return time.atOffset(ZoneOffset.UTC).atZoneSameInstant(ReportRange.ZONE).toLocalDateTime(); }
    private ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,message); }
}
