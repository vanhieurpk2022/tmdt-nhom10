package com.nhom10.tmdt.service.user;

import com.nhom10.tmdt.config.*;
import com.nhom10.tmdt.dto.user.*;
import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.repo.*;
import com.nhom10.tmdt.rest.UserController;
import com.nhom10.tmdt.security.FactoryAccountBlockedException;
import com.nhom10.tmdt.service.imp.EmailSevice;
import org.junit.jupiter.api.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.net.http.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class FactoryLoginLockTest {
    final JwtService jwt = mock(JwtService.class);
    final UserRepository users = mock(UserRepository.class);
    final BCryptPasswordEncoder passwords = mock(BCryptPasswordEncoder.class);
    final FacebookAvatarService avatars = mock(FacebookAvatarService.class);
    final UserServiceImp service = new UserServiceImp(jwt, users, passwords, mock(RoleRepository.class),
            mock(FactoryRepository.class), mock(EmailSevice.class), avatars);
    User user;

    @BeforeEach void setUp() {
        user = User.builder().id(42L).email("owner@factory.test").fullname("Test owner").isVerify(true)
                .password("test-only").factoryRole(FactoryRole.OWNER)
                .factory(Factory.builder().factoryStatus(FactoryStatus.SUSPENDED).build())
                .roles(Set.of(Role.builder().name("FACTORY").build())).avatarUrl("https://example.test/avatar.png").build();
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(passwords.matches("correct-password", "test-only")).thenReturn(true);
        ReflectionTestUtils.setField(service, "googleClientId", "test-client");
    }

    @Test void passwordLoginReturnsSpecificForbiddenNoticeAndDoesNotSetCookie() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new UserController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(post("/auth/login").contentType("application/json")
                .content("{\"email\":\"owner@factory.test\",\"password\":\"correct-password\",\"rememberMe\":false}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("FACTORY_ACCESS_BLOCKED"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("bị khóa")))
                .andExpect(cookie().doesNotExist("accessToken"));
        verifyNoInteractions(jwt);
    }

    @Test void invalidPasswordStillReportsCredentialsRatherThanFactoryStatus() {
        var error = assertThrows(AppException.class, () -> service.login(new LoginRequest(user.getEmail(), "wrong", false)));
        assertEquals(ErrorCode.INVALID_CREDENTIALS, error.getErrorCode());
        verifyNoInteractions(jwt);
    }

    @Test void currentUserLookupCannotRestoreBlockedSession() {
        assertThrows(FactoryAccountBlockedException.class, () -> service.getUserByEmail(user.getEmail()));
    }

    @Test void blockedFactoryAlsoCannotLoginThroughGoogleOrFacebook() throws Exception {
        try (var clients = mockStatic(HttpClient.class)) {
            HttpClient client = mock(HttpClient.class);
            @SuppressWarnings("unchecked") HttpResponse<String> response = mock(HttpResponse.class);
            clients.when(HttpClient::newHttpClient).thenReturn(client);
            when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);
            when(response.statusCode()).thenReturn(200);
            when(response.body()).thenReturn("{\"id\":\"test-id\",\"sub\":\"test-id\",\"name\":\"Test owner\",\"email\":\"owner@factory.test\"}");
            assertThrows(FactoryAccountBlockedException.class, () -> service.loginWithGoogle(new GoogleLoginRequest("test-token", false)));
            assertThrows(FactoryAccountBlockedException.class, () -> service.loginWithFacebook(new FacebookLoginRequest("test-token", false)));
            verifyNoInteractions(jwt, avatars);
        }
    }
}
