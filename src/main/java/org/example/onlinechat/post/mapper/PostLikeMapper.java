package org.example.onlinechat.post.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import org.example.onlinechat.post.pojo.entity.PostLike;

@Mapper
public interface PostLikeMapper extends BaseMapper<PostLike> {

        @Update("UPDATE post SET like_count = like_count + #{delta} " +
                "WHERE post_id = #{postId}")
        int incrCount(@Param("targetId") Long targetId,
                      @Param("delta") int delta);

}
