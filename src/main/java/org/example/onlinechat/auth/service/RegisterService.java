package org.example.onlinechat.auth.service;

import jakarta.mail.Message;
import jakarta.mail.internet.InternetAddress;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.security.SecureRandom;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.auth.mapper.RegisterMapper;
import org.example.onlinechat.auth.pojo.dto.EmailReqDto;
import org.example.onlinechat.auth.pojo.dto.RegisterDto;
import org.example.onlinechat.auth.pojo.vo.RegisterVo;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.RedisCommonString;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.common.exception.ExternalServiceException;
import org.example.onlinechat.user.pojo.entity.User;
import org.springframework.beans.BeanUtils;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessagePreparator;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import static org.example.onlinechat.config.DefaultAvatarUtils.USER_DEFAULT_AVATAR;

@Service
@RequiredArgsConstructor
public class RegisterService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long CODE_TTL_MINUTES = 5;

    private final PasswordEncoder passwordEncoder;
    private final RegisterMapper registerMapper;
    private final JavaMailSenderImpl mailSender;
    private final StringRedisTemplate stringRedisTemplate;
    private final LoginService loginService;

    public RegisterVo register(RegisterDto registerDto,
                               HttpServletRequest request,
                               HttpServletResponse response) {

        String codeKey = RedisCommonString.REGISTER_EMAIL_CODE_KEY.key(registerDto.getEmail());
        String cachedCode = stringRedisTemplate.opsForValue().get(codeKey);

        if (cachedCode == null) {
            throw new BusinessException(ErrorCode.VERIFICATION_CODE_EXPIRED);
        }

        if (!cachedCode.equals(registerDto.getAuthCode())) {
            throw new BusinessException(ErrorCode.VERIFICATION_CODE_INVALID);
        }
        User user = new User();
        user.setUsername(registerDto.getUsername());
        user.setPassword(passwordEncoder.encode(registerDto.getPassword()));
        user.setEmail(registerDto.getEmail());
        user.setAvatar(USER_DEFAULT_AVATAR);
        registerMapper.register(user);
        RegisterVo registerVo = new RegisterVo();
        BeanUtils.copyProperties(user, registerVo);
        registerVo.setAuthenticated(false);
        try {
            LoginUser loginUser = new LoginUser(user.getUserId());
            loginService.establishSession(loginUser, request, response);

            // 只有会话建立流程正常完成，才设置为 true
            registerVo.setAuthenticated(true);
        } catch (RuntimeException exception) {
            // 用户已经创建成功，不能再报告“注册失败”
        }

        stringRedisTemplate.delete(codeKey);

        return registerVo;
    }

    public void sendMail(EmailReqDto emailReqDto) {
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));

        MimeMessagePreparator preparator = mimeMessage -> {
            mimeMessage.setRecipient(
                    Message.RecipientType.TO,
                    new InternetAddress(emailReqDto.getEmail())
            );
            mimeMessage.setFrom(
                    new InternetAddress(mailSender.getUsername())
            );

            mimeMessage.setText("您的验证码是：" + code + "，" + CODE_TTL_MINUTES + "分钟内有效。");
        };

        try {
            mailSender.send(preparator);
        } catch (MailException exception) {
            throw new ExternalServiceException(ErrorCode.MAIL_SEND_FAILED);
        }
        String codeKey = RedisCommonString.REGISTER_EMAIL_CODE_KEY.key(emailReqDto.getEmail());
        stringRedisTemplate.opsForValue().set(codeKey, code, CODE_TTL_MINUTES, TimeUnit.MINUTES);
    }
}
