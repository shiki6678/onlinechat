package org.example.onlinechat.user.controller;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.Result;
import org.example.onlinechat.user.service.UserService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RequiredArgsConstructor
@RestController
@RequestMapping("/user")
public class UserController {
    private final UserService userService;
    @GetMapping("/{userId}")
    public Result getUserDetail(@AuthenticationPrincipal LoginUser loginUser,
                                @PathVariable("userId") Integer selectId){
        return Result.success(userService.getUserDetail(loginUser,selectId));
    }
}
