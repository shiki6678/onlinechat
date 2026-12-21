package org.example.onlinechat.bar;

import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.GlobalExceptionHandle;
import org.example.onlinechat.config.SecurityConfig;
import org.example.onlinechat.bar.controller.BarController;
import org.example.onlinechat.bar.service.BarService;
import org.example.onlinechat.bar.service.BarFollowService;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class BarControllerTests {
    static AnnotationConfigWebApplicationContext context;
    static MockMvc mvc;
    static BarService service;
    @Configuration(proxyBeanMethods = false)
    @EnableWebSecurity @EnableWebMvc
    @Import({SecurityConfig.class, BarController.class, GlobalExceptionHandle.class})
    static class Config {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
        @Bean BarFollowService follows() { return mock(BarFollowService.class); }
        @Bean BarService service() { return mock(BarService.class); }
    }
    @BeforeAll static void start() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext()); context.register(Config.class); context.refresh();
        service = context.getBean(BarService.class);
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
    @Test void publicDetailAndPrivateLists() throws Exception {
        mvc.perform(get("/bar/5")).andExpect(status().isOk());
        verify(service).getBarDetail(5, null);
        mvc.perform(get("/bar/following")).andExpect(status().isUnauthorized());
        mvc.perform(get("/bar/created")).andExpect(status().isUnauthorized());
        verifyNoMoreInteractions(service);
    }

    @Test void discoveryIsPublicAndUsesOnlySessionIdentity() throws Exception {
        mvc.perform(get("/bar/list")).andExpect(status().isOk());
        verify(service).discover(1, "hot", null);
        mvc.perform(get("/bar/list").session(session()).param("userId", "99")
                .param("page", "2").param("sort", "latest")).andExpect(status().isOk());
        verify(service).discover(2, "latest", new LoginUser(3));
        mvc.perform(get("/bar/list").param("page", "bad")).andExpect(status().isBadRequest());
        verifyNoMoreInteractions(service);
    }

    @Test void listsUseSessionIdentity() throws Exception {
        mvc.perform(get("/bar/following").session(session()).param("userId", "99")).andExpect(status().isOk());
        mvc.perform(get("/bar/created").session(session()).param("userId", "99").param("page", "2"))
                .andExpect(status().isOk());
        verify(service).following(1, new LoginUser(3));
        verify(service).created(2, new LoginUser(3));
        mvc.perform(get("/bar/created").session(session()).param("page", "bad")).andExpect(status().isBadRequest());
    }
}
