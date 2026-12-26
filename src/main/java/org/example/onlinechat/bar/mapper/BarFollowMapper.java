package org.example.onlinechat.bar.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.*;
import org.example.onlinechat.bar.pojo.entity.BarFollow;

@Mapper
public interface BarFollowMapper extends BaseMapper<BarFollow> {
    record Context(int ownerId, Integer userStatus, int status, long version) {}

    @Select("""
        SELECT b.create_id AS ownerId, u.status AS userStatus,
               COALESCE(f.status, 0) AS status, COALESCE(f.version, 0) AS version
        FROM bar b
        LEFT JOIN user u ON u.user_id = #{userId}
        LEFT JOIN bar_follow f ON f.bar_id = b.bar_id AND f.user_id = #{userId}
        WHERE b.bar_id = #{barId} AND b.status = 1
        FOR SHARE OF b
        """)
    Context context(@Param("barId") int barId, @Param("userId") int userId);

    // 必须先更新 status 再推进 version。取消时保留记录以拒绝迟到的关注。
    @Insert("""
        INSERT INTO bar_follow (user_id, bar_id, status, version)
        VALUES (#{userId}, #{barId}, #{status}, #{version}) AS incoming
        ON DUPLICATE KEY UPDATE
          status = IF(incoming.version > bar_follow.version, incoming.status, bar_follow.status),
          version = GREATEST(bar_follow.version, incoming.version)
        """)
    void upsert(@Param("barId") int barId, @Param("userId") int userId,
                @Param("status") int status, @Param("version") long version);
}
