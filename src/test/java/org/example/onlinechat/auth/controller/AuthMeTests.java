package org.example.onlinechat.auth.controller;

import org.example.onlinechat.auth.mapper.LoginMapper;
import org.example.onlinechat.auth.service.LoginService;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.GlobalExceptionHandle;
import org.example.onlinechat.config.PasswordConfig;
import org.example.onlinechat.config.SecurityConfig;
import org.example.onlinechat.user.pojo.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringJUnitConfig(AuthMeTests.TestConfig.class)
@WebAppConfiguration
class AuthMeTests {
    @Autowired
    private WebApplicationContext context;
    @Autowired
    private LoginMapper loginMapper;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        reset(loginMapper);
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
                .andExpect(jsonPath("$.data", aMapWithSize(3)))
                .andExpect(jsonPath("$.data.userId").value(3))
                .andExpect(jsonPath("$.data.username").value("current-name"))
                .andExpect(jsonPath("$.data.avatar").value("https://example.com/avatar.png"))
                .andExpect(jsonPath("$.data.password").doesNotExist())
                .andExpect(jsonPath("$.data.email").doesNotExist())
                .andExpect(jsonPath("$.data.status").doesNotExist());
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
        var securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        new LoginUser(3), null,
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
        user.setUsername("current-name");
        user.setAvatar("https://example.com/avatar.png");
        return user;
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfig.class, PasswordConfig.class,
            AuthController.class, GlobalExceptionHandle.class})
    static class TestConfig {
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
