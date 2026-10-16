package org.example.onlinechat.auth.service;


import jakarta.mail.Message;
import jakarta.mail.internet.InternetAddress;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.auth.mapper.RegisterMapper;
import org.example.onlinechat.auth.pojo.dto.RegisterDto;

import org.example.onlinechat.auth.pojo.vo.RegisterVo;
import org.example.onlinechat.config.JwtUtils;
import org.example.onlinechat.user.pojo.entity.User;

import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.MimeMessagePreparator;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;


import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class RegisterService {
    private final PasswordEncoder passwordEncoder;
    private final RegisterMapper registerMapper;
    private final JavaMailSenderImpl mailSender;



    public RegisterVo register(RegisterDto registerDto) {
       //sendMail(registerDto.getEmail());
        User user = new User();
        user.setUsername(registerDto.getUsername());
        String password =passwordEncoder.encode(registerDto.getPassword());
        user.setPassword(password);
        user.setEmail(registerDto.getEmail());
        registerMapper.register(user);
        RegisterVo registerVo = new RegisterVo();
        registerVo.setUsername(user.getUsername());
        registerVo.setUserId(user.getUserId());
        registerVo.setAvatar(registerMapper.register_avatar(registerVo));
        Map<String,Object> map = new HashMap<>();
        map.put("userid",user.getUserId());
        registerVo.setToken(JwtUtils.getJwtSecret(map));
        return registerVo;

    }

    public void sendMail(RegisterDto registerDto) {
        String to = registerDto.getEmail();
        String code = String.format("%06d", new SecureRandom().nextInt(1_000_000));

        MimeMessagePreparator preparator = mimeMessage -> {
            mimeMessage.setRecipient(
                    Message.RecipientType.TO,
                    new InternetAddress(to)
            );
            mimeMessage.setFrom(
                    new InternetAddress(mailSender.getUsername())
            );
            mimeMessage.setText("您的验证码是：" + code + "，5分钟内有效。");
        };

        try {
            mailSender.send(preparator);
        } catch (MailException exception) {
            System.err.println("邮件发送失败：" + exception.getMessage());
        }
    }

}
