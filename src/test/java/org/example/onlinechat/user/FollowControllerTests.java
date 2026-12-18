package org.example.onlinechat.user;

import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.GlobalExceptionHandle;
import org.example.onlinechat.config.SecurityConfig;
import org.example.onlinechat.user.controller.FollowController;
import org.example.onlinechat.user.service.FollowService;
import org.example.onlinechat.user.pojo.vo.FollowStateVo;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.*;
import org.springframework.mock.web.*;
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
import java.util.List;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class FollowControllerTests {
    static AnnotationConfigWebApplicationContext context;
    static MockMvc mvc;
    static FollowService service;
    @Configuration(proxyBeanMethods = false)
    @EnableWebSecurity @EnableWebMvc
    @Import({SecurityConfig.class, FollowController.class, GlobalExceptionHandle.class})
    static class Config {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
        @Bean FollowService service() { return mock(FollowService.class); }
    }
    @BeforeAll static void start() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext()); context.register(Config.class); context.refresh();
        service = context.getBean(FollowService.class);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }
    @AfterAll static void close() { context.close(); SecurityContextHolder.clearContext(); }
    @BeforeEach void resetService() { reset(service); SecurityContextHolder.clearContext(); }
    static MockHttpSession session() {
        var state = SecurityContextHolder.createEmptyContext();
        state.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(new LoginUser(3), null,
                List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        var session = new MockHttpSession(context.getServletContext());
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, state);
        return session;
    }
    @Test void endpointsRequireLoginAndWritesRequireCsrf() throws Exception {
        mvc.perform(get("/user/friends")).andExpect(status().isUnauthorized());
        mvc.perform(get("/user/following")).andExpect(status().isUnauthorized());
        mvc.perform(get("/user/followers")).andExpect(status().isUnauthorized());
        mvc.perform(get("/user/4/follow")).andExpect(status().isUnauthorized());
        mvc.perform(put("/user/4/follow").param("status", "1").with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(put("/user/4/follow").param("status", "1").session(session())).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }
    @Test void usesSessionActorAndValidatesRequestParameters() throws Exception {
        mvc.perform(put("/user/4/follow").session(session()).with(csrf()).param("status", "0").param("userId", "9"))
                .andExpect(status().isOk());
        verify(service).setFollow(4, 0, new LoginUser(3));
        mvc.perform(put("/user/4/follow").session(session()).with(csrf())).andExpect(status().isBadRequest());
        mvc.perform(put("/user/4/follow").session(session()).with(csrf()).param("status", "bad")).andExpect(status().isBadRequest());
    }
    @Test void relationAndFriendsUseOnlyCurrentViewer() throws Exception {
        when(service.state(4, new LoginUser(3))).thenReturn(new FollowStateVo(true, true, true, true));
        mvc.perform(get("/user/4/follow").session(session())).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mutual").value(true));
        mvc.perform(get("/user/friends").session(session()).param("userId", "9")).andExpect(status().isOk());
        verify(service).friends(1, new LoginUser(3));
        mvc.perform(get("/user/following").session(session()).param("page", "2").param("userId", "9"))
                .andExpect(status().isOk());
        verify(service).following(2, new LoginUser(3));
        mvc.perform(get("/user/followers").session(session()).param("page", "2").param("userId", "9"))
                .andExpect(status().isOk());
        verify(service).followers(2, new LoginUser(3));
        mvc.perform(get("/user/followers").session(session()).param("page", "bad")).andExpect(status().isBadRequest());
        mvc.perform(get("/user/following").session(session()).param("page", "bad")).andExpect(status().isBadRequest());
    }
}
