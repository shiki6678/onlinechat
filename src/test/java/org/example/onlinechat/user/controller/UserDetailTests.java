package org.example.onlinechat.user.controller;

import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.GlobalExceptionHandle;
import org.example.onlinechat.config.SecurityConfig;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.example.onlinechat.user.service.ProfileService;
import org.example.onlinechat.user.service.UserService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Real controllers/services/security with a small in-memory Mapper; no database, Redis or OSS calls.
class UserDetailTests {
    private static final Map<Integer, User> USERS = new HashMap<>();
    private static AnnotationConfigWebApplicationContext context;
    private static MockMvc mvc;

    @BeforeAll
    static void startContext() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(TestConfig.class);
        context.refresh();
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @BeforeEach
    void resetUsers() {
        SecurityContextHolder.clearContext();
        USERS.clear();
        USERS.put(3, user(3));
        USERS.put(9, user(9));
    }

    @AfterAll
    static void closeContext() {
        if (context != null) context.close();
        SecurityContextHolder.clearContext();
    }

    @Test
    void guestReceivesOnlyPublicFieldsAndNoStore() throws Exception {
        mvc.perform(get("/user/3"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.data", aMapWithSize(11)))
                .andExpect(jsonPath("$.data.followedBarCount").value(nullValue()))
                .andExpect(jsonPath("$.data.createdBarCount").value(nullValue()))
                .andExpect(jsonPath("$.data.followerCount").value(nullValue()))
                .andExpect(jsonPath("$.data.followingCount").value(nullValue()))
                .andExpect(jsonPath("$.data.friendCount").value(nullValue()))
                .andExpect(jsonPath("$.data.canEdit").value(false))
                .andExpect(jsonPath("$.data.privateInfo").value(nullValue()))
                .andExpect(jsonPath("$.data.email").doesNotExist())
                .andExpect(jsonPath("$.data.password").doesNotExist())
                .andExpect(jsonPath("$.data.age").doesNotExist())
                .andExpect(jsonPath("$.data.status").doesNotExist());
    }

    @Test
    void ownerReceivesOnlyAllowedPrivateFields() throws Exception {
        mvc.perform(get("/user/3").session(session(3)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canEdit").value(true))
                .andExpect(jsonPath("$.data.followingCount").value(6))
                .andExpect(jsonPath("$.data.followedBarCount").value(5))
                .andExpect(jsonPath("$.data.createdBarCount").value(2))
                .andExpect(jsonPath("$.data.friendCount").value(2))
                .andExpect(jsonPath("$.data.followerCount").value(3))
                .andExpect(jsonPath("$.data.privateInfo", aMapWithSize(3)))
                .andExpect(jsonPath("$.data.privateInfo.email").value("user3@example.com"))
                .andExpect(jsonPath("$.data.privateInfo.age").value(20))
                .andExpect(jsonPath("$.data.privateInfo.gender").value(1))
                .andExpect(jsonPath("$.data.password").doesNotExist())
                .andExpect(jsonPath("$.data.privateInfo.password").doesNotExist());
    }

    @Test
    void otherViewerCannotForgeIdentityUsingQueryParameters() throws Exception {
        mvc.perform(get("/user/3").session(session(9))
                        .param("viewerId", "3").param("isSelf", "true").param("canEdit", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value(3))
                .andExpect(jsonPath("$.data.followedBarCount").value(nullValue()))
                .andExpect(jsonPath("$.data.createdBarCount").value(nullValue()))
                .andExpect(jsonPath("$.data.canEdit").value(false))
                .andExpect(jsonPath("$.data.followingCount").value(nullValue()))
                .andExpect(jsonPath("$.data.friendCount").value(nullValue()))
                .andExpect(jsonPath("$.data.privateInfo").value(nullValue()));
    }

    @Test
    void sameUrlDoesNotReuseOwnerPrivateResponseForOtherVisitors() throws Exception {
        mvc.perform(get("/user/3").session(session(3)))
                .andExpect(jsonPath("$.data.canEdit").value(true));
        mvc.perform(get("/user/3").session(session(9)))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.data.privateInfo").value(nullValue()));
        mvc.perform(get("/user/3"))
                .andExpect(jsonPath("$.data.privateInfo").value(nullValue()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc", "2147483648"})
    void invalidTargetReturns400(String id) throws Exception {
        mvc.perform(get("/user/" + id)).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2})
    void unavailableTargetDoesNotExposePrivateFieldsEvenWithOldOwnerSession(int status) throws Exception {
        USERS.get(3).setStatus(status);
        mvc.perform(get("/user/3").session(session(3)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("USER_NOT_FOUND"))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    @Test
    void missingTargetDoesNotInvalidateViewerSession() throws Exception {
        MockHttpSession session = session(3);
        mvc.perform(get("/user/999").session(session))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("USER_NOT_FOUND"));
        assertFalse(session.isInvalid());
        mvc.perform(get("/user/3").session(session))
                .andExpect(jsonPath("$.data.canEdit").value(true));
    }

    @Test
    void retiredProfileGetCannotReturnLegacyPrivateResponse() throws Exception {
        mvc.perform(get("/user/profile").session(session(3)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    @Test
    void multipartUpdateStillUsesSessionOwnerAndKeepsTheOtherAccountUnchanged() throws Exception {
        mvc.perform(multipart("/user/profile/update").file(profilePart()).session(session(3))
                        .param("userId", "9").with(request -> { request.setMethod("PUT"); return request; })
                        .with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(1))
                .andExpect(jsonPath("$.data.username").value("updated"));
        assertEquals("updated", USERS.get(3).getUsername());
        assertEquals("user9", USERS.get(9).getUsername());
        mvc.perform(get("/user/3").session(session(3)))
                .andExpect(jsonPath("$.data.privateInfo.age").value(21));
    }

    @Test
    void updateRequiresBothAuthenticationAndCsrf() throws Exception {
        mvc.perform(multipart("/user/profile/update").file(profilePart())
                        .with(request -> { request.setMethod("PUT"); return request; }).with(csrf()))
                .andExpect(status().isUnauthorized());
        mvc.perform(multipart("/user/profile/update").file(profilePart()).session(session(3))
                        .with(request -> { request.setMethod("PUT"); return request; }))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("CSRF_INVALID"));
        assertEquals("user3", USERS.get(3).getUsername());
    }

    private static MockMultipartFile profilePart() {
        return new MockMultipartFile("profile", "", "application/json",
                "{\"username\":\"updated\",\"bio\":\"updated bio\",\"age\":21,\"gender\":1}"
                        .getBytes(StandardCharsets.UTF_8));
    }

    private static MockHttpSession session(int userId) {
        var identity = SecurityContextHolder.createEmptyContext();
        identity.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new LoginUser(userId), null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        var session = new MockHttpSession(context.getServletContext());
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, identity);
        return session;
    }

    private static User user(int userId) {
        User user = new User();
        user.setUserId(userId);
        user.setUsername("user" + userId);
        user.setAvatar("/avatar.png");
        user.setBio("public bio");
        user.setEmail("user" + userId + "@example.com");
        user.setAge(20);
        user.setGender(1);
        user.setPassword("must-not-be-returned");
        user.setStatus(1);
        return user;
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfig.class, UserController.class, GlobalExceptionHandle.class})
    static class TestConfig {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
        @Bean UserService userService(UserMapper mapper) {
            var follows = org.mockito.Mockito.mock(org.example.onlinechat.user.service.FollowService.class);
            org.mockito.Mockito.when(follows.counts(org.mockito.ArgumentMatchers.anyInt()))
                    .thenReturn(new org.example.onlinechat.user.pojo.vo.FollowCountsVo(6, 2, 3));
            var bars = org.mockito.Mockito.mock(org.example.onlinechat.bar.service.BarService.class);
            org.mockito.Mockito.when(bars.counts(org.mockito.ArgumentMatchers.anyInt()))
                    .thenReturn(new org.example.onlinechat.bar.pojo.vo.BarCountsVo(5, 2));
            return new UserService(mapper, follows, bars);
        }
        // Construct the update service directly: avatar is absent, so no OSS client is needed.
        @Bean ProfileController profileController(UserMapper mapper) {
            return new ProfileController(new ProfileService(mapper));
        }
        @Bean UserMapper userMapper() {
            return (UserMapper) Proxy.newProxyInstance(UserMapper.class.getClassLoader(), new Class<?>[]{UserMapper.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "toString" -> "InMemoryUserMapper";
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "equals" -> proxy == args[0];
                        case "selectById" -> USERS.get((Integer) args[0]);
                        case "getProfile" -> USERS.get(((User) args[0]).getUserId());
                        case "updateProfile" -> {
                            User user = USERS.get((Integer) args[0]);
                            if (user == null) yield 0;
                            user.setUsername((String) args[1]);
                            user.setBio((String) args[2]);
                            user.setAge((Integer) args[3]);
                            user.setGender((Integer) args[4]);
                            if (args[5] != null) user.setAvatar((String) args[5]);
                            yield 1;
                        }
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
        }
    }
}
