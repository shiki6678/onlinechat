package org.example.onlinechat.post.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import org.example.onlinechat.post.pojo.entity.Post;

@Mapper
public interface PostMapper extends BaseMapper<Post> {
    @Update("UPDATE post SET `count` = COALESCE(`count`, 0) + 1 WHERE post_id = #{postId} AND status = 1")
    int incrementCommentCount(@Param("postId") Integer postId);

    @Update("UPDATE post SET `count` = `count` - 1 WHERE post_id = #{postId} AND `count` > 0 " +
            "AND (status = 1 OR (status = 2 AND author_id = #{userId}))")
    int decrementCommentCount(@Param("postId") Integer postId, @Param("userId") Integer userId);
}
