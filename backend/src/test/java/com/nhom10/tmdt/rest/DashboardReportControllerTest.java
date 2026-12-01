package com.nhom10.tmdt.rest;

import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.security.FactoryAccess;
import com.nhom10.tmdt.service.report.DashboardReportService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class DashboardReportControllerTest {
    @Test void factoryCannotOverrideOwnFactoryForReportOrDrillDown() {
        var service=mock(DashboardReportService.class);var access=mock(FactoryAccess.class);
        when(access.currentUser()).thenReturn(User.builder().factory(Factory.builder().id(1L).build()).build());
        var controller=new DashboardReportController(service,access);var request=new MockHttpServletRequest();
        request.setServletPath("/manager/dashboard/report");
        controller.report(request,999L,null,null,"all","AUTO");
        verify(service).report(eq(1L),isNull(),isNull(),eq("all"),eq("AUTO"));
        controller.details(request,999L,null,null,"all","AUTO","orders",null,null,null,0,20);
        verify(service).details(eq(1L),isNull(),isNull(),eq("all"),eq("AUTO"),eq("orders"),isNull(),isNull(),isNull(),eq(0),eq(20));
        when(service.export(any(),any(),any(),any(),any(),any(),any(),any(),any())).thenReturn("csv");
        controller.export(request,999L,null,null,"all","AUTO","orders",null,null,null);
        verify(service).export(eq(1L),isNull(),isNull(),eq("all"),eq("AUTO"),eq("orders"),isNull(),isNull(),isNull());
    }
    @Test void adminCanFilterAFactoryWithoutUsingFactoryIdentity() {
        var service=mock(DashboardReportService.class);var access=mock(FactoryAccess.class);
        var controller=new DashboardReportController(service,access);var request=new MockHttpServletRequest();
        request.setServletPath("/admin/dashboard/report");
        controller.report(request,2L,null,null,"all","AUTO");
        verify(service).report(eq(2L),isNull(),isNull(),eq("all"),eq("AUTO"));verifyNoInteractions(access);
    }
}
