package org.example.onlinechat.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.example.onlinechat.user.pojo.entity.User;

@Mapper
public interface ProfileMapper extends BaseMapper<User> {
    @Select("select user_id,username, avatar,bio,gender, age from user where user_id=#{userId}")
    User getProfile(User user);
    @Update("""
    UPDATE user
    SET username = #{username},
        bio = #{bio},
        age = #{age},
        gender = #{gender},
        avatar = COALESCE(#{avatarUrl}, avatar)
    WHERE user_id = #{userId}
    """)
    int updateProfile(
            @Param("userId") Integer userId,
            @Param("username") String username,
            @Param("bio") String bio,
            @Param("age") Integer age,
            @Param("gender") Integer gender,
            @Param("avatarUrl") String avatarUrl
    );
}
