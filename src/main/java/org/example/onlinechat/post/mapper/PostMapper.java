package org.example.onlinechat.post.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.example.onlinechat.post.pojo.entity.Post;

@Mapper
public interface PostMapper extends BaseMapper<Post> {
    @Update("""
            UPDATE post SET title = #{title}, content = #{content}
            WHERE post_id = #{postId} AND author_id = #{userId} AND status IN (1, 2) AND moderation_status = 1
            """)
    int editContent(@Param("postId") Integer postId, @Param("userId") Integer userId, @Param("title") String title, @Param("content") String content);

    @Select("SELECT status FROM post WHERE post_id = #{postId}")
    Integer findStatus(@Param("postId") Integer postId);

    @Select("SELECT status FROM post WHERE post_id = #{postId} FOR SHARE")
    Integer readStatusForShare(@Param("postId") Integer postId);

    @Update("""
            UPDATE post SET like_count = like_count + #{delta}
            WHERE post_id = #{postId} AND status = 1
              AND (#{delta} = 1 OR (#{delta} = -1 AND like_count > 0))
            """)
    int updateLikeCount(@Param("postId") Integer postId, @Param("delta") int delta);

    @Update("""
            UPDATE post SET `count` = COALESCE(`count`, 0) + 1
            WHERE post_id = #{postId} AND status = 1 AND moderation_status = 1
            """)
    int incrementCommentCount(@Param("postId") Integer postId);

    @Update("""
            UPDATE post SET `count` = `count` - 1
            WHERE post_id = #{postId} AND moderation_status = 1 AND `count` > 0
              AND (status = 1 OR (status = 2 AND author_id = #{userId}))
            """)
    int decrementCommentCount(@Param("postId") Integer postId, @Param("userId") Integer userId);

    @Select("""
            SELECT author_id
            FROM post
            WHERE post_id = #{postId}
            """)
    Integer findAuthorId(Integer postId);
}
