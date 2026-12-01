package com.nhom10.tmdt.security;

import com.nhom10.tmdt.config.JwtService;
import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.repo.*;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.*;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FactorySessionLockTest {
    final UserRepository users = mock(UserRepository.class);
    final JwtService jwt = mock(JwtService.class);
    final UserSecuritySeviceImp details = new UserSecuritySeviceImp(users, mock(RoleRepository.class));
    final JwtFilter filter = new JwtFilter(jwt, details);
    User user;

    @BeforeEach void setUp() {
        user = User.builder().email("staff@factory.test").password("test-only").isVerify(true)
                .factoryRole(FactoryRole.STAFF).factory(Factory.builder().factoryStatus(FactoryStatus.ACTIVE).build())
                .roles(Set.of(Role.builder().name("STAFF").build())).build();
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        // JWT được mock hoàn toàn; không dùng khóa ký hoặc tài khoản thật.
        when(jwt.extractUsername("test-token")).thenReturn(user.getEmail());
        when(jwt.validateToken(eq("test-token"), any())).thenReturn(true);
    }
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    MockHttpServletRequest request(String path) {
        var request = new MockHttpServletRequest("GET", path);
        request.setServletPath(path); request.setCookies(new Cookie("accessToken", "test-token"));
        return request;
    }

    @Test void tokenIssuedBeforeLockStopsWorkingOnNextRequestAndWorksAfterReopening() throws Exception {
        var chain = mock(FilterChain.class);
        filter.doFilter(request("/manager/orders"), new MockHttpServletResponse(), chain);
        assertNotNull(SecurityContextHolder.getContext().getAuthentication());
        SecurityContextHolder.clearContext();
        user.getFactory().setFactoryStatus(FactoryStatus.SUSPENDED);
        var response = new MockHttpServletResponse();
        var deniedChain = mock(FilterChain.class);
        filter.doFilter(request("/manager/orders"), response, deniedChain);
        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("FACTORY_ACCESS_BLOCKED"));
        assertTrue(response.getContentAsString().contains("bị khóa"));
        assertEquals(0, response.getCookie("accessToken").getMaxAge());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verifyNoInteractions(deniedChain);
        user.getFactory().setFactoryStatus(FactoryStatus.ACTIVE);
        filter.doFilter(request("/manager/orders"), new MockHttpServletResponse(), chain);
        assertNotNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test void sessionLookupReturnsLockNoticeInsteadOfAnonymousSession() throws Exception {
        user.getFactory().setFactoryStatus(FactoryStatus.SUSPENDED);
        var response = new MockHttpServletResponse();
        filter.doFilter(request("/auth/me"), response, mock(FilterChain.class));
        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("FACTORY_ACCESS_BLOCKED"));
    }

    @Test void staleBlockedCookieDoesNotPreventLogoutOrLoginWithAnotherAccount() throws Exception {
        user.getFactory().setFactoryStatus(FactoryStatus.SUSPENDED);
        for (String path : List.of("/auth/logout", "/auth/login", "/auth/google", "/auth/facebook")) {
            var request = request(path); request.setMethod("POST");
            var chain = mock(FilterChain.class);
            filter.doFilter(request, new MockHttpServletResponse(), chain);
            verify(chain).doFilter(eq(request), any());
        }
        verifyNoInteractions(users);
    }

    @Test void reopeningFactoryDoesNotUnlockAnIndividuallyBannedEmployee() throws Exception {
        user.setStatus(UserStatus.BANNED);
        var response = new MockHttpServletResponse();
        filter.doFilter(request("/manager/orders"), response, mock(FilterChain.class));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
}
