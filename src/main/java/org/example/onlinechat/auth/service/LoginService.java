package org.example.onlinechat.auth.service;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.onlinechat.auth.mapper.LoginMapper;
import org.example.onlinechat.auth.pojo.dto.LoginDto;
import org.example.onlinechat.auth.pojo.vo.CurrentUserVo;

import org.example.onlinechat.common.LoginUser;

import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.user.pojo.entity.User;

import org.springframework.dao.DataAccessException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class LoginService {
    private final LoginMapper loginMapper;
    private final PasswordEncoder passwordEncoder;
    private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
    private final SecurityContextRepository securityContextRepository;


    @Transactional
    public LoginUser login(
            LoginDto dto,
            HttpServletRequest request,
            HttpServletResponse response) {

        LoginUser loginUser = authenticate(dto);

        establishSession(loginUser, request, response);

        return loginUser;
    }

    public LoginUser authenticate(LoginDto dto) {
        User query = new User();
        query.setEmail(dto.getEmail());

        User user = loginMapper.selectByEmail(query);//查询数据库

        /*
         * 密码和用户的校验
         * */
        if (user == null
                || !passwordEncoder.matches(
                dto.getPassword(), user.getPassword())) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }

        // 0屏蔽、1正常：仅1允许登录
        if (!Integer.valueOf(1).equals(user.getStatus())) {
            throw new BusinessException(ErrorCode.NO_PERMISSION);
        }

        return new LoginUser(user.getUserId(),user.getRole());
    }



    public CurrentUserVo getCurrentUser(LoginUser loginUser, HttpServletRequest request) {
        if (loginUser == null) {
            return null;
        }

        User user = loginMapper.selectCurrentUserById(loginUser.userId());


        if (user == null
                || !Integer.valueOf(1).equals(user.getStatus())
                || loginUser.role() == null
                || !loginUser.role().equals(user.getRole())) {
            SecurityContextHolder.clearContext();
            HttpSession session = request.getSession(false);

            if (session != null) {
                session.invalidate();
            }

            return null;
        }



        CurrentUserVo vo = new CurrentUserVo();
        vo.setUserId(user.getUserId());
        vo.setUsername(user.getUsername());
        vo.setAvatar(user.getAvatar());
        vo.setRole(user.getRole());
        return vo;
    }

    public Map<String, String> getCsrf(CsrfToken csrfToken) {
        return Map.of(
                "headerName", csrfToken.getHeaderName(),
                "token", csrfToken.getToken()
        );
    }


    @Transactional
    public void establishSession(
            LoginUser loginUser,
            HttpServletRequest request,
            HttpServletResponse response) {

        // 与管理员操作锁定同一行，避免验密期间已被封禁的账号创建会话。
        if (!loginUser.userId().equals(loginMapper.lockActiveForLogin(loginUser.userId(), loginUser.role()))) {
            throw new BusinessException(ErrorCode.NO_PERMISSION);
        }

        // 创建“已经认证成功”的身份，密码不放进会话
        Authentication authentication =
                UsernamePasswordAuthenticationToken.authenticated(
                        loginUser,
                        null,
                        buildAuthorities(loginUser.role())
                );

        try {
            // 执行 SecurityConfig 中配置的组合策略：
            // 轮换已有 Session ID，清理旧 CSRF Token
            sessionAuthenticationStrategy.onAuthentication(
                    authentication, request, response
            );

            SecurityContext context =
                    SecurityContextHolder.createEmptyContext();

            context.setAuthentication(authentication);

            // 让当前请求能够读取这个身份
            SecurityContextHolder.setContext(context);

            // 显式保存，让后续请求也能恢复身份
            securityContextRepository.saveContext(
                    context, request, response
            );
        } catch (RuntimeException exception) {
            SecurityContextHolder.clearContext();
            throw exception;
        }

        // 密码登录和注册自动登录共用此入口，时间写入失败不影响已建立的会话。
        try {
            loginMapper.updateLastLogin(loginUser.userId());
        } catch (DataAccessException exception) {
            log.warn("更新最后登录时间失败，userId={}", loginUser.userId(), exception);
        }
    }

    private List<GrantedAuthority> buildAuthorities(Integer role) {
        List<GrantedAuthority> authorities = new ArrayList<>();

        // 所有登录用户均拥有普通用户权限
        authorities.add(new SimpleGrantedAuthority("ROLE_USER"));

        // 平台管理员额外拥有管理员权限
        if (Integer.valueOf(1).equals(role)) {
            authorities.add(new SimpleGrantedAuthority("ROLE_ADMIN"));
        }

        return authorities;
    }



}
