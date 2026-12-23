package org.example.onlinechat.notification.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.GlobalExceptionHandle;
import org.example.onlinechat.config.SecurityConfig;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.notification.pojo.vo.NotificationVo;
import org.example.onlinechat.notification.service.NotificationInboxService;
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

class NotificationControllerTests {
    static AnnotationConfigWebApplicationContext context;
    static MockMvc mvc;
    static NotificationInboxService service;
    @Configuration(proxyBeanMethods = false)
    @EnableWebSecurity @EnableWebMvc
    @Import({SecurityConfig.class, NotificationController.class, GlobalExceptionHandle.class})
    static class Config {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
        @Bean NotificationInboxService service() { return mock(NotificationInboxService.class); }
    }
    @BeforeAll static void start() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext()); context.register(Config.class); context.refresh();
        service = context.getBean(NotificationInboxService.class);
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
    @Test void requiresSessionAndCsrf() throws Exception {
        mvc.perform(get("/notification")).andExpect(status().isUnauthorized());
        mvc.perform(get("/notification/unread-count")).andExpect(status().isUnauthorized());
        for (String path : List.of("/notification/9/read", "/notification/read-all")) {
            mvc.perform(put(path).with(csrf())).andExpect(status().isUnauthorized());
            mvc.perform(put(path).session(session())).andExpect(status().isForbidden());
        }
        verifyNoInteractions(service);
    }

    @Test void alwaysUsesSessionReceiver() throws Exception {
        var viewer = new LoginUser(3);
        when(service.unreadCount(viewer)).thenReturn(4L);
        mvc.perform(get("/notification").session(session()).param("receiverId", "9")).andExpect(status().isOk());
        verify(service).list(viewer, 1, "all");
        mvc.perform(get("/notification").session(session()).param("page", "2").param("category", "comment"))
                .andExpect(status().isOk());
        verify(service).list(viewer, 2, "comment");
        mvc.perform(get("/notification/unread-count").session(session()).param("receiverId", "9"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").value(4));
        mvc.perform(put("/notification/3000000000/read").session(session()).with(csrf()).param("receiverId", "9"))
                .andExpect(status().isOk());
        verify(service).markRead(viewer, 3000000000L);
        mvc.perform(put("/notification/read-all").session(session()).with(csrf()).param("receiverId", "9"))
                .andExpect(status().isOk());
        verify(service).markAllRead(viewer);
    }

    @Test void serializesPageWithPublicNavigationFields() throws Exception {
        var reply = new NotificationVo();
        reply.setNotificationId(15L);
        reply.setType(2);
        reply.setTargetAvailable(true);
        reply.setPostId(10);
        reply.setRootId(21);
        reply.setCommentId(22);
        reply.setCommentContent("reply");
        var page = new Page<NotificationVo>(1, 20, 1);
        page.setRecords(List.of(reply));
        when(service.list(new LoginUser(3), 1, "comment")).thenReturn(page);
        mvc.perform(get("/notification").session(session()).param("category", "comment"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(1))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].read").value(false))
                .andExpect(jsonPath("$.data.records[0].targetAvailable").value(true))
                .andExpect(jsonPath("$.data.records[0].rootId").value(21))
                .andExpect(jsonPath("$.data.records[0].commentId").value(22))
                .andExpect(jsonPath("$.data.records[0].receiverId").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.records[0].eventKey").doesNotHaveJsonPath());
    }

    @Test void rejectsInvalidParametersAndMapsInaccessibleNotificationTo404() throws Exception {
        mvc.perform(get("/notification").session(session()).param("page", "bad")).andExpect(status().isBadRequest());
        mvc.perform(put("/notification/bad/read").session(session()).with(csrf())).andExpect(status().isBadRequest());
        doThrow(new BusinessException(ErrorCode.NOTIFICATION_NOT_FOUND)).when(service).markRead(new LoginUser(3), 9L);
        mvc.perform(put("/notification/9/read").session(session()).with(csrf()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.errorCode").value("NOTIFICATION_NOT_FOUND"));
    }
}
