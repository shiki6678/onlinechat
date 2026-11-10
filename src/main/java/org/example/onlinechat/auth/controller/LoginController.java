package org.example.onlinechat.auth.controller;


import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.auth.pojo.dto.LoginDto;
import org.example.onlinechat.auth.service.LoginService;
import org.example.onlinechat.common.Result;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RequiredArgsConstructor
@RestController
public class LoginController {
    //
    private final LoginService loginService;
    @PostMapping("/login")
    public Result login(@RequestBody@Valid LoginDto dto){

         return Result.success(loginService.login(dto));
    }
}
