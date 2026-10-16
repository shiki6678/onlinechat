package org.example.onlinechat.user.controller;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.Result;
import org.example.onlinechat.user.service.ProfileService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/user")
public class ProfileController {

    private final ProfileService profileService;

    //通过@RequestAttribute注解获取拦截器里的userid信息
    @GetMapping("/profile")
    public Result getProfile(@RequestAttribute("userid")Integer userid)
    {
        return Result.success(profileService.getProfile(userid));
    }


}
