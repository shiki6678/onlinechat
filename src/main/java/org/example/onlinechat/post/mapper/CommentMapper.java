package org.example.onlinechat.post.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.example.onlinechat.post.pojo.entity.Comment;

@Mapper
public interface CommentMapper extends BaseMapper<Comment> {
}
