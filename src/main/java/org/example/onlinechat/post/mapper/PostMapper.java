package org.example.onlinechat.post.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.example.onlinechat.post.pojo.entity.Post;

@Mapper
public interface PostMapper extends BaseMapper<Post> {
}
