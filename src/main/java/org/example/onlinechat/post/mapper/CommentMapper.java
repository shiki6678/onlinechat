package org.example.onlinechat.post.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.example.onlinechat.post.pojo.entity.Comment;

import java.util.List;

@Mapper
public interface CommentMapper extends BaseMapper<Comment> {
    @Update("""
            UPDATE comment SET reply_count = reply_count + 1
            WHERE comment_id = #{rootId} AND post_id = #{postId}
              AND root_id IS NULL AND status = 1 AND moderation_status = 1
            """)
    int incrementReplyCount(@Param("rootId") Integer rootId, @Param("postId") Integer postId);

    @Select("""
            SELECT comment_id, post_id, author_id, root_id, reply_count, status, moderation_status
            FROM comment WHERE comment_id = #{commentId} FOR UPDATE
            """)
    Comment selectForUpdate(@Param("commentId") Integer commentId);

    @Update("""
            UPDATE comment SET reply_count = reply_count - 1
            WHERE comment_id = #{rootId} AND post_id = #{postId}
              AND root_id IS NULL AND status IN (1, 2) AND reply_count > 0
            """)
    int decrementReplyCount(@Param("rootId") Integer rootId, @Param("postId") Integer postId);

    // 恢复旧回复允许根楼层是占位；发布新回复仍走 incrementReplyCount。
    @Update("""
            UPDATE comment SET reply_count = reply_count + 1
            WHERE comment_id = #{rootId} AND post_id = #{postId}
              AND root_id IS NULL AND status IN (1, 2)
            """)
    int restoreReplyCount(@Param("rootId") Integer rootId, @Param("postId") Integer postId);

    @Select("""
            <script>
            
            SELECT comment_id, root_id, parent_id, author_id, reply_user_id, content, create_time#查询二级评论
            FROM (
                #批量查询一级评论，再根据根id分组
                SELECT comment_id, root_id, parent_id, author_id, reply_user_id, content, create_time,
                       ROW_NUMBER() OVER (
                           PARTITION BY root_id ORDER BY create_time, comment_id
                       ) AS rn
                FROM comment
                WHERE post_id = #{postId} AND status = 1 AND moderation_status = 1 AND root_id IN
                <foreach collection="rootIds" item="id" open="(" separator="," close=")">
                    #{id}
                </foreach>
            ) AS ranked
            WHERE rn &lt;= 3
            ORDER BY root_id, rn
            </script>
            """)
    List<Comment> selectReplyPreview(@Param("postId") Integer postId, @Param("rootIds") List<Integer> rootIds);
}
