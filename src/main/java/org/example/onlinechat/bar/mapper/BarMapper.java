package org.example.onlinechat.bar.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.bar.pojo.vo.GetBarDetailVo;

import java.util.List;

@Mapper
public interface BarMapper extends BaseMapper<Bar> {
    String BAR_VIEW = """
        SELECT b.bar_id, b.bar_name, b.bar_avatar, b.bar_bio,
               (SELECT COUNT(*) FROM post p WHERE p.bar_id=b.bar_id AND p.status=1) AS postCount,
               COALESCE(f.status=1, FALSE) AS followed,
               COALESCE(b.create_id=u.user_id, FALSE) AS owner,
               (u.user_id IS NOT NULL AND b.create_id!=u.user_id) AS canFollow
        FROM bar b
        LEFT JOIN user u ON u.user_id=#{userId} AND u.status=1
        LEFT JOIN bar_follow f ON f.bar_id=b.bar_id AND f.user_id=u.user_id
        """;

    @Select(BAR_VIEW + " WHERE b.bar_id=#{barId}")
    GetBarDetailVo detail(@Param("barId") int barId, @Param("userId") Integer userId);

    @Select(BAR_VIEW + " WHERE f.status=1 ORDER BY f.update_time DESC, f.id DESC")
    IPage<GetBarDetailVo> following(IPage<GetBarDetailVo> page, @Param("userId") int userId);

    @Select(BAR_VIEW + " WHERE b.create_id=u.user_id ORDER BY b.create_time DESC, b.bar_id DESC")
    IPage<GetBarDetailVo> created(IPage<GetBarDetailVo> page, @Param("userId") int userId);

    record FollowerCount(int barId, long total) {}

    @Select("""
        <script>
        SELECT f.bar_id, COUNT(*) AS total FROM bar_follow f
        JOIN user u ON u.user_id=f.user_id AND u.status=1
        WHERE f.status=1 AND f.bar_id IN
        <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
        GROUP BY f.bar_id
        </script>
        """)
    List<FollowerCount> followerCounts(@Param("ids") List<Integer> ids);

    @Select("""
        SELECT COUNT(*) FROM bar_follow f JOIN bar b ON b.bar_id=f.bar_id
        WHERE f.user_id=#{userId} AND f.status=1
        """)
    long followedBarCount(@Param("userId") int userId);

    @Select("SELECT COUNT(*) FROM bar WHERE create_id=#{userId}")
    long createdBarCount(@Param("userId") int userId);

}
