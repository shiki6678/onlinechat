package org.example.onlinechat.auth.controller;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.auth.service.LoginService;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.Result;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/auth")
public class AuthController {

    private final LoginService loginService;

    @GetMapping("/me")
    public Result getMe(
            @AuthenticationPrincipal LoginUser loginUser,
            HttpServletRequest request) {
        return Result.success(loginService.getCurrentUser(loginUser, request));
    }

    @GetMapping("/csrf")
    public Result getCsrf(CsrfToken csrfToken) {
        return Result.success(loginService.getCsrf(csrfToken));
    }
}
