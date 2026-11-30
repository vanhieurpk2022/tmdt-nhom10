package com.nhom10.tmdt.service.order;

import com.nhom10.tmdt.dto.admin.AdminFactoryStatusRequest;
import com.nhom10.tmdt.dto.admin.AdminFactoryUpdateRequest;
import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.service.admin.AdminFactoryService;
import com.nhom10.tmdt.service.factory.FactoryOrderService;
import com.nhom10.tmdt.dto.admin.UpdateOrderStatusRequest;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfEnvironmentVariable(named = "OILIA_TEST_DATABASE_URL", matches = "jdbc:mysql://localhost:3306/oilia_multi_[0-9a-f]{10}.*")
class AdminFactoryManagementIntegrationTest extends MultiFactoryCheckoutIntegrationTest {
    @Autowired AdminFactoryService factories;
    @Autowired FactoryOrderService factoryOrders;
    @Autowired WebApplicationContext web;
    @Autowired @Qualifier("springSecurityFilterChain") Filter security;

    Long pendingFactory() {
        return tx(() -> {
            var factory = Factory.builder().name("Xưởng test " + UUID.randomUUID()).address("Địa chỉ kiểm thử")
                .typeFactory(1).factoryStatus(FactoryStatus.PENDING).build();
            entityManager.persist(factory);
            entityManager.persist(User.builder().email(UUID.randomUUID()+"@factory.test").username(UUID.randomUUID().toString())
                .fullname("Chủ xưởng test").password("test-only").factory(factory).build());
            entityManager.flush(); return factory.getId();
        });
    }

    @Test void adminFactoryHttpRequiresAdminAndValidInput() throws Exception {
        List<Filter> filters = new ArrayList<>(((FilterChainProxy)security).getFilterChains().getFirst().getFilters());
        // Tài khoản giả chỉ tồn tại trong chuỗi filter của MockMvc, không có JWT hoặc đường tắt ở app thật.
        Filter principal = (request,response,chain) -> {
            String role = ((jakarta.servlet.http.HttpServletRequest)request).getHeader("X-Test-Role");
            if (role != null) SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "admin@factory.test",null,AuthorityUtils.createAuthorityList("ROLE_"+role)));
            chain.doFilter(request,response);
        };
        int authz = 0;
        while (authz < filters.size() && !(filters.get(authz) instanceof AuthorizationFilter)) authz++;
        assertTrue(authz < filters.size()); filters.add(authz,principal);
        var mvc = MockMvcBuilders.webAppContextSetup(web).addFilters(filters.toArray(Filter[]::new)).build();
        mvc.perform(get("/admin/factories")).andExpect(status().isUnauthorized());
        mvc.perform(get("/admin/factories").header("X-Test-Role","USER")).andExpect(status().isForbidden());
        mvc.perform(get("/admin/factories").header("X-Test-Role","FACTORY")).andExpect(status().isForbidden());
        mvc.perform(get("/admin/factories").header("X-Test-Role","ADMIN").param("size","1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.content.length()").value(1));
        Long id = pendingFactory();
        mvc.perform(patch("/admin/factories/{id}/status",id).header("X-Test-Role","ADMIN").contentType("application/json")
            .content("{\"status\":\"ACTIVE\",\"expectedStatus\":\"PENDING\",\"reason\":\"\"}"))
            .andExpect(status().isBadRequest());
        assertEquals(FactoryStatus.PENDING,factories.get(id).summary().status());
        mvc.perform(put("/admin/factories/{id}",id).header("X-Test-Role","ADMIN").contentType("application/json")
            .content("{\"name\":\"\",\"address\":\"Test\",\"phone\":\"not-a-phone\",\"typeFactory\":1}"))
            .andExpect(status().isBadRequest());
    }

    @Test void actualFactoryQueriesSupportSearchPaginationAndCorrectCounts() {
        var page = factories.list(0,1,"Labcos",FactoryStatus.ACTIVE,"name");
        assertEquals(1,page.content().size()); assertTrue(page.stats().total() >= page.totalElements());
        var labcos = page.content().getFirst(); assertEquals(1L,labcos.id()); assertTrue(labcos.productCount()>0); assertTrue(labcos.orderCount()>0);
        var detail = factories.get(1L); assertEquals(labcos.productCount(),detail.summary().productCount());
        assertEquals(labcos.orderCount(),detail.summary().orderCount());
        assertTrue(factories.list(0,10,"%",null,"name").content().isEmpty());
    }

    @Test void approvalRejectionAndHistoryPersistWithoutGrantingRejectedAccount() {
        Long approved = pendingFactory(), rejected = pendingFactory();
        var result = factories.changeStatus(approved,new AdminFactoryStatusRequest(FactoryStatus.ACTIVE,FactoryStatus.PENDING,"Hồ sơ đã được kiểm tra"),"admin@factory.test");
        assertEquals(FactoryStatus.ACTIVE,result.summary().status()); assertEquals(1,result.history().size());
        assertTrue(tx(() -> entityManager.createQuery("select u from User u where u.factory.id=:id",User.class).setParameter("id",approved)
            .getSingleResult().getRoles().stream().anyMatch(role -> "FACTORY".equals(role.getName()))));
        assertThrows(ResponseStatusException.class,() -> factories.changeStatus(approved,new AdminFactoryStatusRequest(FactoryStatus.ACTIVE,FactoryStatus.PENDING,"Thử duyệt lặp lại"),"admin"));
        var refusal = factories.changeStatus(rejected,new AdminFactoryStatusRequest(FactoryStatus.REJECTED,FactoryStatus.PENDING,"Thiếu giấy phép kinh doanh"),"admin@factory.test");
        assertEquals(FactoryStatus.REJECTED,refusal.summary().status());
        assertNull(tx(() -> entityManager.createQuery("select u from User u where u.factory.id=:id",User.class).setParameter("id",rejected).getSingleResult().getFactoryRole()));
        assertEquals(1,factories.get(approved).history().size());
    }

    @Test void profileRoundTripUsesServerVersionAndKeepsBeneficiaryAccount() {
        Long id = pendingFactory();
        tx(() -> {
            var factory = entityManager.find(Factory.class,id);
            factory.setAccountHolder("TEST OWNER"); factory.setAccountNumber("1234567890"); factory.setBankName("Test bank");
            return null;
        });
        var original = factories.get(id);
        var first = factories.update(id,new AdminFactoryUpdateRequest("Xưởng đã cập nhật","Địa chỉ thử","0900000000",
            "Đại diện thử","123456789","Mô tả xưởng",1,original.updatedAt()));
        var second = factories.update(id,new AdminFactoryUpdateRequest("Xưởng đã cập nhật lần hai","Địa chỉ thử","0900000000",
            "Đại diện thử","123456789","Mô tả xưởng",1,first.updatedAt()));
        assertEquals("Xưởng đã cập nhật lần hai",second.summary().name());
        assertEquals(original.accountNumber(),second.accountNumber()); assertEquals(original.bankName(),second.bankName());
        assertThrows(ResponseStatusException.class,() -> factories.update(id,new AdminFactoryUpdateRequest("Không được ghi đè","Địa chỉ thử",
            "0900000000","Đại diện thử","123456789","Mô tả",1,original.updatedAt())));
    }

    @Test void inactiveFactoryBlocksNewCheckoutButCanFulfilExistingChild() {
        var placedFixture = fixture(); var nextFixture = fixture();
        var first = orders.createOrderFromCart(placedFixture.email(),placedFixture.request(null),UUID.randomUUID().toString());
        var own = orders.getCheckout(placedFixture.email(),first.checkoutGroupId()).orders().stream().filter(order -> order.factoryId()==1L).findFirst().orElseThrow();
        String email = tx(() -> {
            var user = User.builder().email(UUID.randomUUID()+"@factory.test").username(UUID.randomUUID().toString()).password("test-only")
                .factory(entityManager.find(Factory.class,1L)).factoryRole(FactoryRole.OWNER).build(); entityManager.persist(user); return user.getEmail();
        });
        factories.changeStatus(1L,new AdminFactoryStatusRequest(FactoryStatus.INACTIVE,FactoryStatus.ACTIVE,"Tạm ngừng nhận đơn để bảo trì"),"admin@factory.test");
        try {
            assertThrows(ResponseStatusException.class,() -> orders.createOrderFromCart(nextFixture.email(),nextFixture.request(null),UUID.randomUUID().toString()));
            var principal = org.springframework.security.core.userdetails.User.withUsername(email).password("test-only").roles("FACTORY").build();
            factoryOrders.updateOrderStatus(principal,own.id(),UpdateOrderStatusRequest.builder().status(OrderStatus.CONFIRMED).build());
            assertEquals(OrderStatus.CONFIRMED,orders.getOrder(placedFixture.email(),own.id()).status());
            assertEquals(0,orderRows.countByUserId(nextFixture.userId()));
        } finally {
            factories.changeStatus(1L,new AdminFactoryStatusRequest(FactoryStatus.ACTIVE,FactoryStatus.INACTIVE,"Đã bảo trì xong và mở lại"),"admin@factory.test");
        }
    }
}
