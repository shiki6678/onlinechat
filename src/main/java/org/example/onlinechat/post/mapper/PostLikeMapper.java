package org.example.onlinechat.post.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import org.example.onlinechat.post.pojo.entity.PostLike;

@Mapper
public interface PostLikeMapper extends BaseMapper<PostLike> {

    @Select("""
            SELECT EXISTS (
                SELECT 1 FROM post_like
                WHERE post_id = #{postId} AND user_id = #{userId} AND status = 1
            )
            """)
    boolean hasLiked(@Param("postId") Integer postId, @Param("userId") Integer userId);

    @Insert("""
            INSERT INTO post_like (post_id, user_id, status, version)
            VALUES (#{postId}, #{userId}, 0, 0)
            ON DUPLICATE KEY UPDATE id = id
            """)
    int initLike(@Param("postId") Integer postId, @Param("userId") Integer userId);

    @Select("""
            SELECT id, post_id, user_id, status, version, create_time FROM post_like
            WHERE post_id = #{postId} AND user_id = #{userId} FOR UPDATE
            """)
    PostLike getLikeForUpdate(@Param("postId") Integer postId, @Param("userId") Integer userId);

    @Update("""
            UPDATE post_like SET status = #{status}, version = #{version}
            WHERE post_id = #{postId} AND user_id = #{userId} AND version < #{version}
            """)
    int updateLikeStatus(@Param("postId") Integer postId, @Param("userId") Integer userId,
                         @Param("status") Integer status, @Param("version") long version);

}
