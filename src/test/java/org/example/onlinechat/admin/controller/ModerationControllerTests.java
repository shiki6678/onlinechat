package org.example.onlinechat.admin.controller;

import org.example.onlinechat.admin.controller.*;
import org.example.onlinechat.admin.pojo.dto.ModerationStatusDto;
import org.example.onlinechat.admin.service.*;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.GlobalExceptionHandle;
import org.example.onlinechat.config.SecurityConfig;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.*;
import org.springframework.mock.web.MockServletContext;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ModerationControllerTests {
    @Configuration(proxyBeanMethods = false)
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfig.class, BarBlacklistController.class, BarModerationController.class, PostModerationController.class,
            CommentModerationController.class, ModerationQueryController.class, UserModerationController.class,
            GlobalExceptionHandle.class})
    static class Config {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
        @Bean BarModerationService bars() { return mock(BarModerationService.class); }
        @Bean PostModerationService posts() { return mock(PostModerationService.class); }
        @Bean CommentModerationService comments() { return mock(CommentModerationService.class); }
        @Bean ModerationQueryService queries() { return mock(ModerationQueryService.class); }
        @Bean UserModerationService users() { return mock(UserModerationService.class); }
        @Bean BarBlacklistService blacklist() { return mock(BarBlacklistService.class); }
    }

    private final AnnotationConfigWebApplicationContext context = new AnnotationConfigWebApplicationContext();
    private MockMvc mvc;
    private final LoginUser viewer = new LoginUser(2);
    private final LoginUser admin = new LoginUser(1, 1);

    @BeforeAll
    void start() {
        context.setServletContext(new MockServletContext());
        context.register(Config.class);
        context.refresh();
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void globalUserActionsRequireAdminAndCsrf() throws Exception {
        String logout = "/admin/user/2/force-logout";
        String statusPath = "/admin/user/2/status";
        for (var request : List.of(post(logout), patch(statusPath))) {
            mvc.perform(request.with(authentication(login(admin)))).andExpect(status().isForbidden());
        }
        mvc.perform(post(logout).with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(post(logout).with(authentication(login(viewer))).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(patch(statusPath).with(authentication(login(viewer))).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(patch(statusPath).with(authentication(login(admin))).with(csrf())
                .contentType("application/json").content("{\"status\":2}")).andExpect(status().isBadRequest());
        mvc.perform(patch(statusPath).with(authentication(login(admin))).with(csrf())
                .contentType("application/json").content("{\"status\":0}")).andExpect(status().isOk());
        mvc.perform(post(logout).with(authentication(login(admin))).with(csrf())).andExpect(status().isOk());
        verify(context.getBean(UserModerationService.class)).forceLogout(2, null, admin);
        verify(context.getBean(UserModerationService.class)).updateStatus(2, new ModerationStatusDto(0, null), admin);
    }

    @Test
    void barBlacklistRequiresSessionCsrfAndValidStatus() throws Exception {
        var path = "/manage/bar/7/blacklist/3";
        mvc.perform(get("/manage/blacklist")).andExpect(status().isUnauthorized());
        mvc.perform(patch(path).with(authentication(login(viewer)))).andExpect(status().isForbidden());
        mvc.perform(patch(path).with(authentication(login(viewer))).with(csrf())
                .contentType("application/json").content("{\"status\":2}")).andExpect(status().isBadRequest());
        mvc.perform(patch(path).with(authentication(login(viewer))).with(csrf())
                .contentType("application/json").content("{\"status\":0}")).andExpect(status().isOk());
        verify(context.getBean(BarBlacklistService.class)).update(7, 3, new ModerationStatusDto(0, null), viewer);
    }

    @AfterAll
    void close() { context.close(); }

    private UsernamePasswordAuthenticationToken login(LoginUser actor) {
        String role = actor.role() == 1 ? "ROLE_ADMIN" : "ROLE_USER";
        return UsernamePasswordAuthenticationToken.authenticated(actor, null, List.of(new SimpleGrantedAuthority(role)));
    }

    @Test
    void routesRequireSessionAndCsrfAndReserveGlobalBarActionsForAdmin() throws Exception {
        for (String path : List.of("/admin/bar/7/status", "/manage/post/12/status", "/manage/comment/21/status",
                "/manage/bar/7")) {
            mvc.perform(patch(path).with(csrf())).andExpect(status().isUnauthorized());
            mvc.perform(patch(path).with(authentication(login(admin)))).andExpect(status().isForbidden());
        }
        mvc.perform(get("/admin/bars").with(authentication(login(viewer)))).andExpect(status().isForbidden());
        mvc.perform(get("/admin/users")).andExpect(status().isUnauthorized());
        mvc.perform(get("/admin/users").with(authentication(login(viewer)))).andExpect(status().isForbidden());
        mvc.perform(get("/admin/users?role=2").with(authentication(login(admin)))).andExpect(status().isBadRequest());
        mvc.perform(get("/admin/users?status=0").with(authentication(login(admin)))).andExpect(status().isOk());
        mvc.perform(patch("/admin/bar/7/status").with(authentication(login(viewer))).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/admin/bar/7/status").with(authentication(login(admin))).with(csrf())
                .contentType("application/json").content("{\"status\":0}")).andExpect(status().isOk());
        verify(context.getBean(BarModerationService.class)).updateStatus(7, new ModerationStatusDto(0, null), admin);
    }

    @Test
    void sharedRoutesUseSessionAndValidateStatusAndProfile() throws Exception {
        mvc.perform(patch("/manage/post/12/status").with(authentication(login(viewer))).with(csrf())
                .contentType("application/json").content("""
                        {"status":1,"operatorId":1,"barId":999,"operatorRole":2}
                        """)).andExpect(status().isOk());
        verify(context.getBean(PostModerationService.class)).updateStatus(12, new ModerationStatusDto(1, null), viewer);
        mvc.perform(patch("/manage/comment/21/status").with(authentication(login(viewer))).with(csrf())
                .contentType("application/json").content("{\"status\":2}")).andExpect(status().isBadRequest());
        mvc.perform(patch("/manage/bar/7").with(authentication(login(viewer))).with(csrf())
                .contentType("application/json").content("{\"barName\":\" \"}")).andExpect(status().isBadRequest());
    }

    @Test
    void acceptsMultipartProfileAndBindsOnlyProfileFields() throws Exception {
        var profile = new MockMultipartFile("profile", "", "application/json",
                "{\"barName\":\"new\",\"status\":0,\"createId\":99}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var avatar = new MockMultipartFile("avatar", "avatar.png", "image/png", new byte[]{1});
        mvc.perform(multipart(HttpMethod.PATCH, "/manage/bar/7").file(profile).file(avatar)
                .with(authentication(login(viewer))).with(csrf())).andExpect(status().isOk());
        verify(context.getBean(BarModerationService.class)).updateProfile(eq(7),
                argThat(dto -> dto.getBarName().equals("new")), same(avatar), eq(viewer));
    }

    @Test
    void validatesQueryBeforeInvokingManagementLists() throws Exception {
        for (String path : List.of("/manage/posts", "/manage/comments", "/manage/logs")) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(get(path).with(authentication(login(viewer))).param("page", "0"))
                    .andExpect(status().isBadRequest());
            mvc.perform(get(path).with(authentication(login(viewer))).param("barId", "7"))
                    .andExpect(status().isOk());
        }
        mvc.perform(get("/admin/bars").with(authentication(login(admin)))).andExpect(status().isOk());
        verify(context.getBean(ModerationQueryService.class)).posts(eq(viewer),
                argThat(q -> q.page() == 1 && q.barId() == 7));
    }
}
