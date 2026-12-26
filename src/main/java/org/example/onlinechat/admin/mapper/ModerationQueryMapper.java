package org.example.onlinechat.admin.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.example.onlinechat.admin.pojo.dto.ModerationQuery;
import org.example.onlinechat.admin.pojo.vo.ModerationViews.*;

@Mapper
public interface ModerationQueryMapper {
    // 仅查询展示所需字段，所有过滤条件在分页前生效。LOCATE 按字面匹配 % 和 _。
    @Select("""
            <script>
            SELECT b.bar_id, b.bar_name, b.bar_avatar, b.bar_bio, b.create_id,
                   u.username AS owner_name, b.status, b.create_time
            FROM bar b LEFT JOIN user u ON u.user_id=b.create_id
            WHERE 1=1
            <if test="q.barId != null">AND b.bar_id=#{q.barId}</if>
            <if test="q.status != null">AND b.status=#{q.status}</if>
            <if test="q.keyword != null">AND LOCATE(#{q.keyword}, b.bar_name)>0</if>
            ORDER BY b.create_time DESC, b.bar_id DESC
            </script>
            """)
    IPage<BarRow> bars(IPage<BarRow> page, @Param("q") ModerationQuery query);

    @Select("""
            <script>
            SELECT p.post_id, p.bar_id, b.bar_name, p.author_id, u.username AS author_name,
                   p.title, p.content, p.status, p.moderation_status, p.create_time
            FROM post p JOIN bar b ON b.bar_id=p.bar_id LEFT JOIN user u ON u.user_id=p.author_id
            WHERE p.status IN (1,2)
            <if test="q.barId != null">AND p.bar_id=#{q.barId}</if>
            <if test="q.status != null">AND p.moderation_status=#{q.status}</if>
            <if test="q.postId != null">AND p.post_id=#{q.postId}</if>
            <if test="q.keyword != null">
                AND p.status=1 AND (LOCATE(#{q.keyword}, p.title)>0 OR LOCATE(#{q.keyword}, p.content)>0)
            </if>
            ORDER BY p.create_time DESC, p.post_id DESC
            </script>
            """)
    IPage<PostRow> posts(IPage<PostRow> page, @Param("q") ModerationQuery query);

    @Select("""
            <script>
            SELECT c.comment_id, c.post_id, p.bar_id, b.bar_name, c.root_id, c.parent_id,
                   c.author_id, u.username AS author_name, c.content, p.status AS post_status,
                   c.moderation_status, c.create_time
            FROM comment c JOIN post p ON p.post_id=c.post_id JOIN bar b ON b.bar_id=p.bar_id
            LEFT JOIN user u ON u.user_id=c.author_id
            WHERE c.status=1 AND p.status IN (1,2)
            <if test="q.barId != null">AND p.bar_id=#{q.barId}</if>
            <if test="q.status != null">AND c.moderation_status=#{q.status}</if>
            <if test="q.postId != null">AND c.post_id=#{q.postId}</if>
            <if test="q.keyword != null">AND p.status=1 AND LOCATE(#{q.keyword}, c.content)>0</if>
            ORDER BY c.create_time DESC, c.comment_id DESC
            </script>
            """)
    IPage<CommentRow> comments(IPage<CommentRow> page, @Param("q") ModerationQuery query);

    @Select("""
            <script>
            SELECT l.log_id, l.operator_id, u.username AS operator_name, l.operator_role,
                   l.target_type, l.target_id, l.bar_id, b.bar_name, l.action_type,
                   l.before_value, l.after_value, l.reason, l.create_time
            FROM moderation_log l LEFT JOIN user u ON u.user_id=l.operator_id
            LEFT JOIN bar b ON b.bar_id=l.bar_id
            WHERE 1=1
            <if test="q.barId != null">AND l.bar_id=#{q.barId}</if>
            <if test="q.actionType != null">AND l.action_type=#{q.actionType}</if>
            <if test="q.keyword != null">
                AND (LOCATE(#{q.keyword}, l.reason)>0 OR LOCATE(#{q.keyword}, u.username)>0)
            </if>
            ORDER BY l.create_time DESC, l.log_id DESC
            </script>
            """)
    IPage<LogRow> logs(IPage<LogRow> page, @Param("q") ModerationQuery query);
}
