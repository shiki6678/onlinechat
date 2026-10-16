package org.example.onlinechat.auth.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.example.onlinechat.user.pojo.entity.User;


@Mapper
public interface LoginMapper {

    @Select("select password,avatar,username,user_id from user where email=#{email}")
    User findByEmail(User user);

}
