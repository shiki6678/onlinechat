package org.example.onlinechat.auth.service;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.auth.mapper.LoginMapper;
import org.example.onlinechat.auth.pojo.dto.LoginDto;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;

import org.example.onlinechat.config.JwtUtils;
import org.example.onlinechat.auth.pojo.vo.LoginVo;
import org.example.onlinechat.user.pojo.entity.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class LoginService {
    private final LoginMapper loginMapper;
    private final PasswordEncoder passwordEncoder;

    public LoginVo login(LoginDto dto) {
        User user = new User();
        user.setEmail(dto.getEmail());
        user= loginMapper.selectByEmail(user);
        if (user == null || !passwordEncoder.matches(dto.getPassword(), user.getPassword())) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        LoginVo loginVo = new LoginVo();
        loginVo.setUsername(user.getUsername());
        loginVo.setAvatar(user.getAvatar());
        loginVo.setUserId(user.getUserId());
        Map<String,Object> map = new HashMap<>();
        map.put("userid",user.getUserId());
       loginVo.setToken(JwtUtils.getJwtSecret(map));


        return loginVo;

    }
}
