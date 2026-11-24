package org.example.onlinechat.post.pojo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreatePostDto {
    @NotNull(message = "吧信息不能为空")
    @Positive(message = "吧ID必须为正整数")
    private Integer barId;
    @Size(max=30,message = "标题不能超过30个字符")
    @NotBlank(message = "标题不能为空")
    private String title;
    @NotBlank(message = "内容不能为空")
    @Size(max=1000,message = "长度超过限制,最多支持1000个字符")
    private String content;
}
