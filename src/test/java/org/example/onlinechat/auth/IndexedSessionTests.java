package org.example.onlinechat.auth;

import org.example.onlinechat.common.LoginUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;

import java.util.List;
import java.util.Set;
import jakarta.servlet.http.Cookie;
import java.util.Base64;
import java.nio.charset.StandardCharsets;
import org.springframework.session.web.http.SessionRepositoryFilter;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "spring.session.data.redis.namespace=test:onlinechat:sessions:${random.uuid}")
@EnabledIfSystemProperty(named = "verify.sessions", matches = "true")
class IndexedSessionTests {
    @Autowired FindByIndexNameSessionRepository<? extends Session> sessions;
    @Autowired SessionRepositoryFilter<?> sessionFilter;
    @Autowired WebApplicationContext context;

    @Test
    void revokedCookieReturnsAuthRequiredOnReadAndOnStaleCsrfWrite() throws Exception {
        var mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(sessionFilter).apply(springSecurity()).build();
        Session session = login(9);
        Cookie cookie = new Cookie("SESSION", Base64.getEncoder().encodeToString(
                session.getId().getBytes(StandardCharsets.UTF_8)));
        try {
            mvc.perform(get("/admin/users").cookie(cookie)).andExpect(status().isForbidden());
            mvc.perform(post("/admin/user/2/force-logout").cookie(cookie).header("X-CSRF-TOKEN", "wrong"))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.errorCode").value("CSRF_INVALID"));
        } finally {
            sessions.deleteById(session.getId());
        }
        mvc.perform(get("/admin/users").cookie(cookie)).andExpect(status().isUnauthorized());
        mvc.perform(post("/admin/user/2/force-logout").cookie(cookie).header("X-CSRF-TOKEN", "old"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.errorCode").value("AUTH_REQUIRED"));
    }

    private Session login(int id) {
        Session session = sessions.createSession();
        var token = UsernamePasswordAuthenticationToken.authenticated(new LoginUser(id), null, List.of());
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(token));
        return session;
    }

    @Test
    void indexesSecurityContextImmediatelyAndIsolatesUsers() {
        Session phone = login(7), laptop = login(7), other = login(8);
        try {
            var devices = sessions.findByPrincipalName("7");
            assertEquals(Set.of(phone.getId(), laptop.getId()), devices.keySet());
            devices.keySet().forEach(sessions::deleteById);
            assertNull(sessions.findById(phone.getId()));
            assertNull(sessions.findById(laptop.getId()));
            assertNotNull(sessions.findById(other.getId()));
        } finally {
            for (Session session : List.of(phone, laptop, other)) sessions.deleteById(session.getId());
        }
    }
}
