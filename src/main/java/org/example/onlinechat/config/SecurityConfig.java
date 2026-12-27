package org.example.onlinechat.config;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.http.protocol.HTTP;
import org.example.onlinechat.common.Result;
import org.example.onlinechat.common.exception.ErrorCode;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.savedrequest.NullRequestCache;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.List;

@Configuration
public class SecurityConfig {

    // 保存和恢复登录身份
    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    // 将CSRF Token保存在Session中
    @Bean
    public CsrfTokenRepository csrfTokenRepository() {
        return new HttpSessionCsrfTokenRepository();
    }

    // 登录成功时：轮换已有Session ID，清理旧CSRF Token
    @Bean
    public SessionAuthenticationStrategy sessionAuthenticationStrategy(
            CsrfTokenRepository csrfTokenRepository) {

        return new CompositeSessionAuthenticationStrategy(
                List.of(
                        new ChangeSessionIdAuthenticationStrategy(),
                        new CsrfAuthenticationStrategy(csrfTokenRepository)
                )
        );
    }

    /*
    * 在进入controller之前拦截请求
    * */
    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            SecurityContextRepository securityContextRepository,
            CsrfTokenRepository csrfTokenRepository,
            ObjectMapper objectMapper) {

        http
                // 统一禁止缓存安全接口响应，Controller只负责参数与调用。
                .headers(headers -> headers.cacheControl(Customizer.withDefaults()))

                // 从登录时使用的同一个Repository恢复身份
                .securityContext(context -> context
                        .securityContextRepository(securityContextRepository)
                        .requireExplicitSave(true)
                )

                // 有需要时才创建Session
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                )

                // 保留CSRF保护，使用已有的Token存储组件
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository)
                )

                // 接口访问规则
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()

                        .requestMatchers(
                                HttpMethod.POST,
                                "/login",
                                "/register",
                                "/register/email"
                        ).permitAll()

                        .requestMatchers(HttpMethod.GET, "/bar/following", "/bar/created").authenticated()
                        .requestMatchers(
                                HttpMethod.GET,
                                "/auth/me",
                                "/auth/csrf",
                                "/bar/list",
                                "/bar/{barId}",
                                "/bar/{barId}/posts",
                                "/post/{postId}",
                                "/search/post",
                                "/search/bar",
                                "/search/user"

                        ).permitAll()
                        .requestMatchers(HttpMethod.GET,"/").permitAll()
                        .requestMatchers(HttpMethod.GET, "/user/profile", "/user/likes", "/user/friends", "/user/following", "/user/followers", "/user/{targetId}/follow").authenticated()
                        .requestMatchers(HttpMethod.GET, "/user/{userId}", "/user/{userId}/posts").permitAll()
                        .requestMatchers(HttpMethod.GET, "/post/{postId}/comment",
                                "/post/{postId}/comment/{rootId}/replies").permitAll()
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated()
                )

                // API返回JSON，不使用默认登录页面
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)

                // 不保存需要跳转回去的请求
                .requestCache(cache -> cache
                        .requestCache(new NullRequestCache())
                )
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .invalidateHttpSession(true)
                        .clearAuthentication(true)
                        .deleteCookies("SESSION") // 与实际配置的 Cookie 名称一致
                        .logoutSuccessHandler((request, response, authentication) -> {
                            response.setStatus(HttpServletResponse.SC_OK);
                            response.setContentType("application/json");
                            response.setCharacterEncoding("UTF-8");

                            objectMapper.writeValue(
                                    response.getOutputStream(),
                                    Result.success()
                            );
                        })
                )

                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, exception) -> {
                            writeSecurityError(
                                    response, 401,
                                    ErrorCode.AUTH_REQUIRED, objectMapper
                            );
                        })

                        .accessDeniedHandler((request, response, exception) -> {
                            // 旧会话已失效时，写请求可能先被 CSRF 拦截。沿用前端 401 登录失效处理。
                            if (exception instanceof CsrfException && request.getRequestedSessionId() != null
                                    && !request.isRequestedSessionIdValid()) {
                                writeSecurityError(response, 401, ErrorCode.AUTH_REQUIRED, objectMapper);
                                return;
                            }
                            ErrorCode code = exception instanceof CsrfException
                                    ? ErrorCode.CSRF_INVALID
                                    : ErrorCode.NO_PERMISSION;

                            writeSecurityError(
                                    response, 403, code, objectMapper
                            );
                        })
                );

        return http.build();
    }



    private void writeSecurityError(
            HttpServletResponse response,
            int status,
            ErrorCode code,
            ObjectMapper objectMapper) throws IOException {

        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        objectMapper.writeValue(
                response.getOutputStream(),
                Result.error(code)
        );
    }

}
