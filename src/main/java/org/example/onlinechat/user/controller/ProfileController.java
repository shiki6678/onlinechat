package org.example.onlinechat.user.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.Result;
import org.example.onlinechat.user.pojo.dto.UpdateProfileDto;
import org.example.onlinechat.user.service.ProfileService;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.awt.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/user")
public class  ProfileController {

    private final ProfileService profileService;

    // 从Spring Security恢复的会话身份中获取当前用户ID
    @GetMapping("/profile")
    public Result getProfile(@AuthenticationPrincipal LoginUser loginUser)
    {
        return Result.success(profileService.getProfile(loginUser.userId()));
    }

   @PutMapping(value="/profile/update",consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
   public Result updateProfile
           (@AuthenticationPrincipal LoginUser loginUser,
            @Valid @RequestPart("profile") UpdateProfileDto profile,
            @RequestPart(value="avatar",required = false) MultipartFile avatar) {
       return Result.success(profileService.updateProfile(loginUser.userId(),profile,avatar));
   }


}
