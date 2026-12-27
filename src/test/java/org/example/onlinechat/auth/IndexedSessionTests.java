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

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "spring.session.data.redis.namespace=test:onlinechat:sessions:${random.uuid}")
@EnabledIfSystemProperty(named = "verify.sessions", matches = "true")
class IndexedSessionTests {
    @Autowired FindByIndexNameSessionRepository<? extends Session> sessions;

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
