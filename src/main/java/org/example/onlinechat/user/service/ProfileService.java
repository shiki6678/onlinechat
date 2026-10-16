package org.example.onlinechat.user.service;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.user.mapper.ProfileMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.example.onlinechat.user.pojo.vo.ProfileVo;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ProfileService {

    private final ProfileMapper profileMapper;

    public ProfileVo getProfile(Integer userid) {
        User user=new User();
        user.setUserId(userid);

        user=profileMapper.getProfile(user);
        if (user == null) {
            throw new IllegalArgumentException("用户不存在");
        }
        ProfileVo profileVo=new ProfileVo();
        profileVo.setUserId(user.getUserId());
        profileVo.setAvatar(user.getAvatar());
        profileVo.setBio(user.getBio());
        profileVo.setUsername(user.getUsername());
        profileVo.setGender(user.getGender());
        profileVo.setAge(user.getAge());
        return profileVo;
    }
}
