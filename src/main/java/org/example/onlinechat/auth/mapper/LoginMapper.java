package org.example.onlinechat.auth.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.example.onlinechat.user.pojo.entity.User;


@Mapper
public interface LoginMapper extends BaseMapper<User> {

    @Select("""
    SELECT user_id, email, password, status,role
    FROM user
    WHERE email = #{email}
    """)
    User selectByEmail(User user);

    @Select("""
    SELECT user_id, username, avatar, status,role
    FROM user
    WHERE user_id = #{userId}
    """)
    User selectCurrentUserById(@Param("userId") Integer userId);

    @Select("SELECT user_id FROM user WHERE user_id = #{id} AND status = 1 AND role = #{role} FOR UPDATE")
    Integer lockActiveForLogin(@Param("id") Integer id, @Param("role") Integer role);

    @Update("""
            UPDATE user SET last_login = CURRENT_TIMESTAMP
            WHERE user_id = #{userId} AND status = 1
            """)
    int updateLastLogin(@Param("userId") Integer userId);

}
