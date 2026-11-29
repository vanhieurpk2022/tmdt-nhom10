package com.nhom10.tmdt.service.report;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public record ReportRange(LocalDate from, LocalDate to, Grouping grouping) {
    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    public enum Grouping { HOUR, DAY, WEEK, MONTH, QUARTER, YEAR }
    public static ReportRange of(LocalDate from, LocalDate to, String requested, LocalDate today) {
        if (from == null || to == null || from.isAfter(to) || from.getYear() < 2000 || to.isAfter(today))
            throw bad("Chọn đủ khoảng ngày hợp lệ từ năm 2000 đến hôm nay");
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        Grouping group;
        try { group = requested == null || requested.isBlank() || requested.trim().equalsIgnoreCase("AUTO")
                ? days == 1 ? Grouping.HOUR : days <= 31 ? Grouping.DAY : to.isBefore(from.plusYears(1)) ? Grouping.MONTH : Grouping.YEAR
                : Grouping.valueOf(requested.trim().toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException e) { throw bad("Đơn vị biểu đồ không hợp lệ"); }
        ReportRange range = new ReportRange(from, to, group);
        int count = 0;
        for (LocalDateTime t = range.start(from.atStartOfDay()); !t.toLocalDate().isAfter(to); t = range.next(t))
            if (++count > 1200) throw bad("Khoảng xem quá dài cho đơn vị này; hãy chọn tháng, quý hoặc năm");
        return range;
    }
    public ReportRange previous() { long days = ChronoUnit.DAYS.between(from, to) + 1; return new ReportRange(from.minusDays(days), from.minusDays(1), grouping); }
    public boolean contains(LocalDateTime time) { return time != null && !time.toLocalDate().isBefore(from) && !time.toLocalDate().isAfter(to); }
    public LocalDateTime start(LocalDateTime time) {
        return switch (grouping) {
            case HOUR -> time.truncatedTo(ChronoUnit.HOURS);
            case DAY -> time.toLocalDate().atStartOfDay();
            case WEEK -> time.toLocalDate().minusDays(time.getDayOfWeek().getValue() - 1).atStartOfDay();
            case MONTH -> time.toLocalDate().withDayOfMonth(1).atStartOfDay();
            case QUARTER -> time.toLocalDate().withMonth((time.getMonthValue()-1)/3*3+1).withDayOfMonth(1).atStartOfDay();
            case YEAR -> time.toLocalDate().withDayOfYear(1).atStartOfDay();
        };
    }
    public LocalDateTime next(LocalDateTime time) { return switch(grouping) {
        case HOUR -> time.plusHours(1); case DAY -> time.plusDays(1); case WEEK -> time.plusWeeks(1);
        case MONTH -> time.plusMonths(1); case QUARTER -> time.plusMonths(3); case YEAR -> time.plusYears(1);
    }; }
    public String key(LocalDateTime time) { return start(time).toString(); }
    public String label(LocalDateTime time) { return switch(grouping) {
        case HOUR -> time.format(DateTimeFormatter.ofPattern("HH:mm"));
        case DAY, WEEK -> time.format(DateTimeFormatter.ofPattern("dd/MM/uuuu"));
        case MONTH -> time.format(DateTimeFormatter.ofPattern("MM/uuuu"));
        case QUARTER -> "Q"+((time.getMonthValue()-1)/3+1)+"/"+time.getYear();
        case YEAR -> String.valueOf(time.getYear());
    }; }
    private static ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
}
