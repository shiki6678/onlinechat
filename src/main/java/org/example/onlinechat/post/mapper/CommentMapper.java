package org.example.onlinechat.post.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import org.example.onlinechat.post.pojo.entity.Comment;

@Mapper
public interface CommentMapper extends BaseMapper<Comment> {
    @Update("""
            UPDATE comment SET reply_count = reply_count + 1
            WHERE comment_id = #{rootId} AND post_id = #{postId}
              AND root_id IS NULL AND status = 1
            """)
    int incrementReplyCount(@Param("rootId") Integer rootId, @Param("postId") Integer postId);
}
