package org.example.onlinechat.auth.controller;

import org.example.onlinechat.auth.mapper.LoginMapper;
import org.example.onlinechat.auth.mapper.RegisterMapper;
import org.example.onlinechat.auth.service.LoginService;
import org.example.onlinechat.auth.service.RegisterService;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.GlobalExceptionHandle;
import org.example.onlinechat.config.PasswordConfig;
import org.example.onlinechat.config.SecurityConfig;
import org.example.onlinechat.user.pojo.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringJUnitConfig(AuthMeTests.TestConfig.class)
@WebAppConfiguration
class AuthMeTests {
    @Autowired
    private WebApplicationContext context;
    @Autowired
    private LoginMapper loginMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private RegisterMapper registerMapper;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        reset(loginMapper, registerMapper);
        when(loginMapper.lockActiveForLogin(anyInt(), anyInt())).thenAnswer(call -> call.getArgument(0));
        SecurityContextHolder.clearContext();
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity()).build();
    }

    @Test
    void guestReceivesNullWithoutCreatingSession() throws Exception {
        var result = mvc.perform(get("/auth/me"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.code").value(1))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andReturn();

        assertNull(result.getRequest().getSession(false));
        verifyNoInteractions(loginMapper);
    }

    @Test
    void sessionRestoresIdentityAndReturnsOnlyPublicIdentityFields() throws Exception {
        User user = activeUser();
        user.setEmail("private@example.com");
        user.setPassword("password-hash");
        when(loginMapper.selectCurrentUserById(3)).thenReturn(user);

        mvc.perform(get("/auth/me").session(loginSession()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.data", aMapWithSize(4)))
                .andExpect(jsonPath("$.data.role").value(0))
                .andExpect(jsonPath("$.data.userId").value(3))
                .andExpect(jsonPath("$.data.username").value("current-name"))
                .andExpect(jsonPath("$.data.avatar").value("https://example.com/avatar.png"))
                .andExpect(jsonPath("$.data.password").doesNotExist())
                .andExpect(jsonPath("$.data.email").doesNotExist())
                .andExpect(jsonPath("$.data.status").doesNotExist());
    }

    @Test
    void registrationCreatesOrdinarySessionWithoutDatabaseRoleReadback() throws Exception {
        doAnswer(invocation -> {
            User created = invocation.getArgument(0);
            assertNotEquals(Integer.valueOf(1), created.getRole());
            created.setUserId(3);
            return null;
        }).when(registerMapper).register(any(User.class));
        var result = mvc.perform(post("/register").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"new@example.com","username":"new-user",
                                 "password":"test-password","authCode":"123456"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.authenticated").value(true))
                .andReturn();
        var session = (MockHttpSession) result.getRequest().getSession(false);
        var saved = (SecurityContext) session.getAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertEquals(new LoginUser(3, 0), saved.getAuthentication().getPrincipal());
        verify(loginMapper).updateLastLogin(3);
        mvc.perform(get("/admin/probe").session(session)).andExpect(status().isForbidden());
    }

    @Test
    void guestCannotAccessAdminEndpoint() throws Exception {
        mvc.perform(get("/admin/probe"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("AUTH_REQUIRED"));
    }

    @ParameterizedTest
    @CsvSource({"1,0", "3,1"})
    void loginUsesDatabaseRoleRatherThanUserId(int userId, int role) throws Exception {
        User user = activeUser();
        user.setUserId(userId);
        user.setRole(role);
        MockHttpSession session = login(user);
        verify(loginMapper).updateLastLogin(userId);
        var saved = (SecurityContext) session.getAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        var auth = saved.getAuthentication();
        assertEquals(new LoginUser(userId, role), auth.getPrincipal());
        assertEquals(String.valueOf(userId), auth.getName());
        assertNull(auth.getCredentials());
        var authorities = auth.getAuthorities().stream().map(a -> a.getAuthority()).sorted().toList();
        assertEquals(role == 1 ? List.of("ROLE_ADMIN", "ROLE_USER") : List.of("ROLE_USER"), authorities);

        mvc.perform(get("/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value(userId))
                .andExpect(jsonPath("$.data.role").value(role));
        if (role == 1) {
            mvc.perform(get("/admin/probe").session(session)).andExpect(status().isOk());
            mvc.perform(post("/admin/probe").session(session))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.errorCode").value("CSRF_INVALID"));
            mvc.perform(post("/admin/probe").session(session).with(csrf())).andExpect(status().isOk());
        } else {
            mvc.perform(get("/admin/probe").session(session))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.errorCode").value("NO_PERMISSION"));
            mvc.perform(post("/admin/probe").session(session).with(csrf()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.errorCode").value("NO_PERMISSION"));
        }
    }

    @ParameterizedTest
    @CsvSource({"1,0", "0,1"})
    void roleChangeInvalidatesSessionOnNextIdentityCheck(int previous, int current) throws Exception {
        User user = activeUser();
        user.setRole(previous);
        MockHttpSession session = login(user);
        user.setRole(current);
        assertInvalidatedByIdentityCheck(session);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void legacySessionWithoutRoleIsInvalidated(int current) throws Exception {
        User user = activeUser();
        user.setRole(current);
        when(loginMapper.selectCurrentUserById(3)).thenReturn(user);
        assertInvalidatedByIdentityCheck(loginSession(new LoginUser(3, null)));
    }

    private void assertInvalidatedByIdentityCheck(MockHttpSession session) throws Exception {
        mvc.perform(get("/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(nullValue()));
        assertTrue(session.isInvalid());
    }

    private MockHttpSession login(User user) throws Exception {
        user.setPassword(passwordEncoder.encode("test-password"));
        when(loginMapper.selectByEmail(any(User.class))).thenReturn(user);
        when(loginMapper.selectCurrentUserById(user.getUserId())).thenReturn(user);
        var result = mvc.perform(post("/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"user@example.com","password":"test-password"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1))
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    @Test
    void failedSessionSaveDoesNotRecordLogin() {
        var repository = mock(SecurityContextRepository.class);
        doThrow(new IllegalStateException("session unavailable")).when(repository)
                .saveContext(any(), any(), any());
        var service = new LoginService(loginMapper, passwordEncoder,
                mock(SessionAuthenticationStrategy.class), repository);
        assertThrows(IllegalStateException.class, () -> service.establishSession(new LoginUser(3),
                new MockHttpServletRequest(), new MockHttpServletResponse()));
        verify(loginMapper, never()).updateLastLogin(anyInt());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @ParameterizedTest
    @CsvSource({"1,wrong-password,401", "0,test-password,403", "1,test-password,403"})
    void rejectedLoginDoesNotRecordTime(int accountStatus, String password, int expectedStatus) throws Exception {
        when(loginMapper.lockActiveForLogin(anyInt(), anyInt())).thenReturn(null);
        User user = activeUser();
        user.setStatus(accountStatus);
        user.setPassword(passwordEncoder.encode("test-password"));
        when(loginMapper.selectByEmail(any(User.class))).thenReturn(user);
        mvc.perform(post("/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"user@example.com","password":"%s"}
                                """.formatted(password)))
                .andExpect(status().is(expectedStatus));
        verify(loginMapper, never()).updateLastLogin(anyInt());
    }

    @Test
    void failedTimestampWritePreservesAuthenticatedSession() throws Exception {
        when(loginMapper.updateLastLogin(3)).thenThrow(new DataAccessResourceFailureException("write failed"));
        MockHttpSession session = login(activeUser());
        mvc.perform(get("/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value(3));
        verify(loginMapper).updateLastLogin(3);
    }

    @Test
    void repeatedRequestsReadLatestDatabaseProfile() throws Exception {
        User original = activeUser();
        User updated = activeUser();
        updated.setUsername("updated-name");
        when(loginMapper.selectCurrentUserById(3)).thenReturn(original, updated);
        MockHttpSession session = loginSession();

        mvc.perform(get("/auth/me").session(session))
                .andExpect(jsonPath("$.data.username").value("current-name"));
        mvc.perform(get("/auth/me").session(session))
                .andExpect(jsonPath("$.data.username").value("updated-name"));

        verify(loginMapper, times(2)).selectCurrentUserById(3);
        verify(loginMapper, never()).updateLastLogin(anyInt());
    }

    @Test
    void missingAccountInvalidatesSession() throws Exception {
        MockHttpSession session = loginSession();

        mvc.perform(get("/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(nullValue()));

        assertTrue(session.isInvalid());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2})
    void unavailableAccountInvalidatesSession(int status) throws Exception {
        User user = activeUser();
        user.setStatus(status);
        when(loginMapper.selectCurrentUserById(3)).thenReturn(user);
        MockHttpSession session = loginSession();

        mvc.perform(get("/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(nullValue()));

        assertTrue(session.isInvalid());
    }

    @Test
    void databaseFailureDoesNotTurnUserIntoGuestOrInvalidateSession() throws Exception {
        when(loginMapper.selectCurrentUserById(3))
                .thenThrow(new DataAccessResourceFailureException("database unavailable"));
        MockHttpSession session = loginSession();

        mvc.perform(get("/auth/me").session(session))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.errorCode").value("INTERNAL_ERROR"));

        assertFalse(session.isInvalid());
    }

    @Test
    void csrfEndpointRemainsAvailableToGuests() throws Exception {
        mvc.perform(get("/auth/csrf"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.headerName").value("X-CSRF-TOKEN"))
                .andExpect(jsonPath("$.data.token").isNotEmpty());

        verifyNoInteractions(loginMapper);
    }

    private MockHttpSession loginSession() {
        return loginSession(new LoginUser(3));
    }

    private MockHttpSession loginSession(LoginUser principal) {
        var securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        principal, null,
                        List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        MockHttpSession session = new MockHttpSession(context.getServletContext());
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                securityContext);
        return session;
    }

    private User activeUser() {
        User user = new User();
        user.setUserId(3);
        user.setStatus(1);
        user.setRole(0);
        user.setUsername("current-name");
        user.setAvatar("https://example.com/avatar.png");
        return user;
    }

    // 仅在测试上下文注册，使用项目实际的 Spring Security 过滤链。
    @RestController
    static class AdminProbe {
        @GetMapping("/admin/probe")
        String read() { return "ok"; }

        @PostMapping("/admin/probe")
        String write() { return "ok"; }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfig.class, PasswordConfig.class,
            LoginController.class, RegisterController.class, AuthController.class,
            AdminProbe.class, GlobalExceptionHandle.class})
    static class TestConfig {
        @Bean
        RegisterMapper registerMapper() {
            return mock(RegisterMapper.class);
        }

        @Bean
        RegisterService registerService(PasswordEncoder encoder, RegisterMapper mapper, LoginService login) {
            var redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
            when(redis.opsForValue().get(anyString())).thenReturn("123456");
            return new RegisterService(encoder, mapper, mock(JavaMailSenderImpl.class), redis, login);
        }

        @Bean
        LoginMapper loginMapper() {
            return mock(LoginMapper.class);
        }

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }

        @Bean
        LoginService loginService(LoginMapper loginMapper, PasswordEncoder passwordEncoder,
                                  SessionAuthenticationStrategy strategy,
                                  SecurityContextRepository repository) {
            return new LoginService(loginMapper, passwordEncoder, strategy, repository);
        }
    }
}
