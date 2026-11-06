package org.example.onlinechat.auth.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.example.onlinechat.user.pojo.entity.User;


@Mapper
public interface LoginMapper extends BaseMapper<User> {

    @Select("select password,avatar,username,user_id from user where email=#{email}")
    User selectByEmail(User user);

}
