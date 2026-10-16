package org.example.onlinechat.auth.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;

import org.example.onlinechat.auth.pojo.vo.RegisterVo;
import org.example.onlinechat.user.pojo.entity.User;

@Mapper
public interface RegisterMapper {


    @Insert("insert into user(email, password, username)values (#{email},#{password},#{username})")
    @Options(useGeneratedKeys = true, keyProperty = "userId")
    void register(User user);


    @Select("select avatar from user where user_id=#{userId}")
    String register_avatar(RegisterVo registerVo);
}
