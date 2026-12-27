package org.example.onlinechat.bar.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import org.apache.ibatis.annotations.*;

import java.time.LocalDateTime;

@Mapper
public interface BarBlacklistMapper {
    @Select("SELECT status FROM bar_blacklist WHERE bar_id=#{barId} AND user_id=#{userId}")
    Integer status(@Param("barId") int barId, @Param("userId") int userId);

    @Select("SELECT status FROM bar_blacklist WHERE bar_id=#{barId} AND user_id=#{userId} FOR SHARE")
    Integer currentStatus(@Param("barId") int barId, @Param("userId") int userId);

    @Insert("""
            INSERT INTO bar_blacklist(bar_id,user_id,status) VALUES(#{barId},#{userId},#{status})
            ON DUPLICATE KEY UPDATE status=#{status}
            """)
    int save(@Param("barId") int barId, @Param("userId") int userId, @Param("status") int status);

    record Entry(Integer barId, String barName, Integer userId, String username, String avatar,
                 LocalDateTime updateTime) {}

    @Select("""
            <script>
            SELECT x.bar_id,b.bar_name,x.user_id,u.username,u.avatar,x.update_time
            FROM bar_blacklist x JOIN bar b ON b.bar_id=x.bar_id LEFT JOIN user u ON u.user_id=x.user_id
            WHERE x.status=0
            <if test="barId != null">AND x.bar_id=#{barId}</if>
            <if test="keyword != null">AND LOCATE(#{keyword},u.username)>0</if>
            ORDER BY x.update_time DESC,x.id DESC
            </script>
            """)
    IPage<Entry> list(IPage<Entry> page, @Param("barId") Integer barId, @Param("keyword") String keyword);
}
