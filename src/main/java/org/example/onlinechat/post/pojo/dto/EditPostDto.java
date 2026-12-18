package org.example.onlinechat.post.pojo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class EditPostDto {
    @NotBlank(message = "标题不能为空")
    @Size(max = 30, message = "标题不能超过30个字符")
    private String title;

    @NotBlank(message = "内容不能为空")
    @Size(max = 1000, message = "长度超过限制,最多支持1000个字符")
    private String content;
}
