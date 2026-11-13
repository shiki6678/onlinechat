package org.example.onlinechat.bar.pojo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class CreateBarDto {
    @NotBlank(message = "吧名不能为空")
    @Size(min=1,max=10,message = "吧名应在1-10个字符之间")
    private String barName;
    @Size(min=0,max=100,message = "简介不能超过100个字符")
    private String barBio;


}
