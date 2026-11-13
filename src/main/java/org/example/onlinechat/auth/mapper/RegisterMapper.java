package org.example.onlinechat.auth.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;

import org.example.onlinechat.user.pojo.entity.User;

@Mapper
public interface RegisterMapper {


    @Insert("insert into user(email, password, username, avatar)values (#{email},#{password},#{username},#{avatar})")
    @Options(useGeneratedKeys = true, keyProperty = "userId")
    void register(User user);


}
