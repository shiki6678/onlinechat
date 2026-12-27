package org.example.onlinechat.post.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.example.onlinechat.post.pojo.entity.Post;

@Mapper
public interface PostMapper extends BaseMapper<Post> {
    record LikeTarget(Integer authorId, Integer barId) {}

    @Update("""
            UPDATE post SET title = #{title}, content = #{content}
            WHERE post_id = #{postId} AND author_id = #{userId} AND status IN (1, 2) AND moderation_status = 1
            """)
    int editContent(@Param("postId") Integer postId, @Param("userId") Integer userId, @Param("title") String title, @Param("content") String content);

    // 计数会更新帖子，直接获取写锁避免共享锁升级；同吧不同帖的点赞可并行。
    @Select("""
            SELECT p.author_id, p.bar_id
            FROM post p JOIN bar b ON b.bar_id = p.bar_id
            WHERE p.post_id = #{postId} AND p.status = 1 AND p.moderation_status = 1 AND b.status = 1
            FOR UPDATE OF p FOR SHARE OF b
            """)
    LikeTarget lockLikeablePost(@Param("postId") Integer postId);

    @Update("""
            UPDATE post SET like_count = like_count + #{delta}
            WHERE post_id = #{postId} AND status = 1 AND moderation_status = 1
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

    // 管理操作在锁定帖子并鉴权后执行，隐藏或屏蔽帖子仍保留有效评论计数。
    @Update("""
            UPDATE post SET `count` = `count` + #{delta}
            WHERE post_id = #{postId} AND (#{delta} = 1 OR (#{delta} = -1 AND `count` > 0))
            """)
    int adjustModeratedCommentCount(@Param("postId") Integer postId, @Param("delta") int delta);
}
