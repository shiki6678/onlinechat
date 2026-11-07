package org.example.onlinechat.user.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.Result;
import org.example.onlinechat.user.pojo.dto.UpdateProfileDto;
import org.example.onlinechat.user.service.ProfileService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.awt.*;
import java.io.IOException;

@RestController
@RequiredArgsConstructor
@RequestMapping("/user")
public class  ProfileController {

    private final ProfileService profileService;

    //通过@RequestAttribute注解获取拦截器里的userid信息
    @GetMapping("/profile")
    public Result getProfile(@RequestAttribute("userid")Integer userid)
    {
        return Result.success(profileService.getProfile(userid));
    }

   @PutMapping(value="/profile/update",consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
   public Result updateProfile
           (@RequestAttribute("userid")Integer userid,
            @Valid @RequestPart("profile") UpdateProfileDto profile,
            @RequestPart(value="avatar",required = false) MultipartFile avatar)
   throws IOException {
       return Result.success(profileService.updateProfile(userid,profile,avatar));
   }


}
