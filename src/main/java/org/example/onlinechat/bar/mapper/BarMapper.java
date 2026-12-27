package org.example.onlinechat.bar.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.example.onlinechat.bar.pojo.entity.Bar;

import java.util.List;

@Mapper
public interface BarMapper extends BaseMapper<Bar> {
    @Select("SELECT status FROM bar WHERE bar_id = #{barId} FOR SHARE")
    Integer readStatusForShare(@Param("barId") Integer barId);

    String FOLLOWER_COUNTS = """
        SELECT f.bar_id, COUNT(*) AS total
        FROM bar_follow f JOIN user u ON u.user_id=f.user_id AND u.status=1
        WHERE f.status=1
        """;
    String POST_COUNTS = """
        SELECT p.bar_id, COUNT(*) AS total FROM post p
        WHERE p.status=1 AND p.moderation_status=1
        """;
    String FOLLOWED_BARS = """
        FROM bar_follow f JOIN bar b ON b.bar_id=f.bar_id
        WHERE f.user_id=#{userId} AND f.status=1 AND b.status=1
          AND NOT EXISTS (SELECT 1 FROM bar_blacklist x WHERE x.bar_id=b.bar_id AND x.user_id=f.user_id AND x.status=0)
        """;

    // 先分组再关联，避免逐吧执行相关子查询，也保留没有关注或帖子的吧。
    @Select("SELECT b.* FROM bar b "
            + "LEFT JOIN (" + FOLLOWER_COUNTS + " GROUP BY f.bar_id) followers ON followers.bar_id=b.bar_id "
            + "LEFT JOIN (" + POST_COUNTS + " GROUP BY p.bar_id) posts ON posts.bar_id=b.bar_id "
            + "WHERE b.status=1 AND NOT EXISTS (SELECT 1 FROM bar_blacklist x WHERE x.bar_id=b.bar_id AND x.user_id=#{userId} AND x.status=0) "
            + "ORDER BY COALESCE(followers.total,0) DESC, COALESCE(posts.total,0) DESC, b.bar_id DESC")
    IPage<Bar> hot(IPage<Bar> page, @Param("userId") Integer userId);

    @Select("SELECT b.* " + FOLLOWED_BARS + " ORDER BY f.update_time DESC, f.id DESC")
    IPage<Bar> following(IPage<Bar> page, @Param("userId") int userId);

    @Select("SELECT COUNT(*) " + FOLLOWED_BARS)
    long followedBarCount(@Param("userId") int userId);

    record BarCount(int barId, long total) {}

    String PAGE_IDS = """
        <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
        """;

    @Select("<script>" + FOLLOWER_COUNTS
            + " AND f.bar_id IN " + PAGE_IDS + " GROUP BY f.bar_id</script>")
    List<BarCount> followerCounts(@Param("ids") List<Integer> ids);

    @Select("<script>" + POST_COUNTS
            + " AND p.bar_id IN " + PAGE_IDS + " GROUP BY p.bar_id</script>")
    List<BarCount> postCounts(@Param("ids") List<Integer> ids);

}
