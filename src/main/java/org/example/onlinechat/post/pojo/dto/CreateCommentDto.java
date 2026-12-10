package org.example.onlinechat.post.pojo.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NonNull;

@Data
public class CreateCommentDto {
    @NotBlank(message = "评论内容不能为空")
    @Size(max=100,min = 1,message = "长度应在1-100之间")
    private String content;
}
