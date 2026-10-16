package org.example.onlinechat.user.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.example.onlinechat.user.pojo.entity.User;

@Mapper
public interface ProfileMapper{
    @Select("select user_id,username, avatar,bio,gender, age from user where user_id=#{userId}")
    User getProfile(User user);
}
