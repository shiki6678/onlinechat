package org.example.onlinechat.auth.service;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.auth.mapper.LoginMapper;
import org.example.onlinechat.auth.pojo.dto.LoginDto;
import org.example.onlinechat.auth.pojo.vo.CurrentUserVo;

import org.example.onlinechat.common.LoginUser;

import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.user.pojo.entity.User;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class LoginService {
    private final LoginMapper loginMapper;
    private final PasswordEncoder passwordEncoder;
    private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
    private final SecurityContextRepository securityContextRepository;

    public CurrentUserVo getCurrentUser(LoginUser loginUser, HttpServletRequest request) {
        if (loginUser == null) {
            return null;
        }

        User user = loginMapper.selectCurrentUserById(loginUser.userId());
        if (user == null || !Integer.valueOf(1).equals(user.getStatus())) {
            // 账号已不存在或不可用，清除当前身份并注销会话。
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
        return vo;
    }

    public Map<String, String> getCsrf(CsrfToken csrfToken) {
        return Map.of(
                "headerName", csrfToken.getHeaderName(),
                "token", csrfToken.getToken()
        );
    }


    public LoginUser login(LoginDto dto,
                      HttpServletRequest request,
                      HttpServletResponse response){

        LoginUser loginUser = authenticate(dto);

        // 2. 告诉Spring Security：这个身份已经通过验证
        Authentication authentication =
                UsernamePasswordAuthenticationToken.authenticated(
                        loginUser,
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_USER"))
                );

        try {
            // 3. 轮换已有Session ID，并清理旧CSRF Token
            sessionAuthenticationStrategy.onAuthentication(
                    authentication, request, response
            );

            // 4. 创建存放登录身份的上下文
            SecurityContext context =
                    SecurityContextHolder.createEmptyContext();

            context.setAuthentication(authentication);

            // 5. 当前请求也可以读取这个身份
            SecurityContextHolder.setContext(context);

            // 6. 保存到Session，供后续请求恢复
            securityContextRepository.saveContext(
                    context, request, response
            );

            return loginUser;
        } catch (RuntimeException exception) {
            // 保存失败时，清理本次请求中的登录身份
            SecurityContextHolder.clearContext();
            throw exception;
        }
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

        // 0屏蔽、1正常、2预删除：仅1允许登录
        if (!Integer.valueOf(1).equals(user.getStatus())) {
            throw new BusinessException(ErrorCode.NO_PERMISSION);
        }

        return new LoginUser(user.getUserId());
    }


}
