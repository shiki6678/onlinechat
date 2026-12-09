package org.example.onlinechat.auth.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.auth.pojo.dto.EmailReqDto;
import org.example.onlinechat.auth.pojo.dto.RegisterDto;
import org.example.onlinechat.auth.service.RegisterService;
import org.example.onlinechat.common.Result;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RequiredArgsConstructor
@RestController
@RequestMapping("/register")
public class RegisterController {

    private final RegisterService registerService;
    @PostMapping
    public Result register(@RequestBody@Valid RegisterDto registerDto,
                           HttpServletRequest request,
                           HttpServletResponse response)//完成注册
    {
       return  Result.success(registerService.register(registerDto,request,response));


    }

    @PostMapping("/email")
    public Result email(@RequestBody@Valid EmailReqDto emailReqDto)//发送邮件
    {
        registerService.sendMail(emailReqDto);
        return Result.success();
    }
}
