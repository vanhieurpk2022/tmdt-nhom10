package com.nhom10.tmdt.rest;

import com.nhom10.tmdt.dto.ApiResponse;
import com.nhom10.tmdt.dto.admin.dashboard.DashboardReport;
import com.nhom10.tmdt.security.FactoryAccess;
import com.nhom10.tmdt.service.report.DashboardReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;

@RestController @RequiredArgsConstructor
public class DashboardReportController {
    private final DashboardReportService reports;
    private final FactoryAccess access;
    private Long scope(HttpServletRequest request,Long factoryId) {
        return request.getServletPath().startsWith("/manager/") ? access.currentUser().getFactory().getId() : factoryId;
    }
    @GetMapping({"/admin/dashboard/report","/manager/dashboard/report"})
    public ApiResponse<DashboardReport> report(HttpServletRequest request,@RequestParam(required=false) Long factoryId,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required=false) String period,@RequestParam(defaultValue="AUTO") String groupBy) {
        return new ApiResponse<>(200,"Báo cáo doanh thu",reports.report(scope(request,factoryId),from,to,period,groupBy));
    }
    @GetMapping({"/admin/dashboard/report/details","/manager/dashboard/report/details"})
    public ApiResponse<DashboardReport.Details> details(HttpServletRequest request,@RequestParam(required=false) Long factoryId,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required=false) String period,@RequestParam(defaultValue="AUTO") String groupBy,
            @RequestParam(defaultValue="all") String metric,@RequestParam(required=false) String dimension,
            @RequestParam(required=false) String key,@RequestParam(required=false) String bucket,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return new ApiResponse<>(200,"Chi tiết báo cáo",reports.details(scope(request,factoryId),from,to,period,groupBy,metric,dimension,key,bucket,page,size));
    }
    @GetMapping({"/admin/dashboard/report/export","/manager/dashboard/report/export"})
    public org.springframework.http.ResponseEntity<byte[]> export(HttpServletRequest request,@RequestParam(required=false) Long factoryId,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required=false) String period,@RequestParam(defaultValue="AUTO") String groupBy,
            @RequestParam(defaultValue="all") String metric,@RequestParam(required=false) String dimension,
            @RequestParam(required=false) String key,@RequestParam(required=false) String bucket) {
        var csv=reports.export(scope(request,factoryId),from,to,period,groupBy,metric,dimension,key,bucket);
        return org.springframework.http.ResponseEntity.ok().header("Content-Disposition","attachment; filename=report-details.csv")
                .header("Content-Type","text/csv; charset=UTF-8").body(csv.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}
