package org.example.onlinechat.user.mapper;

import org.apache.ibatis.annotations.*;

@Mapper
public interface FollowMapper {
    // status 必须先于 version 赋值，否则判断可能读取已更新的版本。
    @Insert("""
        INSERT INTO user_follow (user_id, target_user_id, status, version)
        VALUES (#{userId}, #{targetId}, #{status}, #{version}) AS incoming
        ON DUPLICATE KEY UPDATE
          status = IF(incoming.version > user_follow.version, incoming.status, user_follow.status),
          version = GREATEST(user_follow.version, incoming.version)
        """)
    int upsert(@Param("userId") Integer userId, @Param("targetId") Integer targetId,
               @Param("status") Integer status, @Param("version") long version);

    @Select("""
        SELECT status FROM user_follow
        WHERE user_id = #{userId} AND target_user_id = #{targetId} AND version < #{version}
        FOR UPDATE
        """)
    Integer findOlderStatusForUpdate(@Param("userId") Integer userId, @Param("targetId") Integer targetId,
                                     @Param("version") long version);

    @Select("""
        SELECT EXISTS (SELECT 1 FROM user_follow
          WHERE user_id=#{userId} AND target_user_id=#{targetId} AND status=1)
        """)
    boolean follows(@Param("userId") Integer userId, @Param("targetId") Integer targetId);
}
