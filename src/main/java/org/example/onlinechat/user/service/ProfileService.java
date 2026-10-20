package org.example.onlinechat.user.service;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.config.AliOSSUtils;
import org.example.onlinechat.user.mapper.ProfileMapper;
import org.example.onlinechat.user.pojo.dto.UpdateProfileDto;
import org.example.onlinechat.user.pojo.entity.User;
import org.example.onlinechat.user.pojo.vo.ProfileVo;
import org.example.onlinechat.user.pojo.vo.UpdateProfileVo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class ProfileService {

    private final ProfileMapper profileMapper;
    @Autowired
    AliOSSUtils aliOSSUtils;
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

    public UpdateProfileVo updateProfile(Integer userid,UpdateProfileDto profile, MultipartFile avatar)
    throws IOException {

        User user=new User();
        user.setUserId(userid);
        if (profileMapper.getProfile(user) == null) {
            throw new IllegalArgumentException("用户不存在");
        }
        if (profile.getGender() != null
                && !Set.of(0, 1, 2).contains(profile.getGender())) {
            throw new IllegalArgumentException("性别参数不正确");
        }
        String avatarUrl = null; // null 表示保留数据库中的原头像
        if (avatar != null) {
            if (avatar.isEmpty()
                    || avatar.getSize() > 2L * 1024 * 1024) {
                throw new IllegalArgumentException("头像不能为空且不能超过 2 MB");
            }
            if (!Set.of("image/jpeg", "image/png", "image/webp", "image/gif")
                    .contains(avatar.getContentType())) {
                throw new IllegalArgumentException("头像格式不支持");
            }
            avatarUrl = aliOSSUtils.upload(avatar);
        }

        int rows = profileMapper.updateProfile(
                userid, profile.getUsername(), profile.getBio(),
                profile.getAge(), profile.getGender(), avatarUrl);
        if (rows != 1) {
            throw new IllegalStateException("资料更新失败");
        }

        User updatedQuery = new User();
        updatedQuery.setUserId(userid);
        User updated = profileMapper.getProfile(updatedQuery);

        UpdateProfileVo vo = new UpdateProfileVo();
        vo.setUsername(updated.getUsername());
        vo.setBio(updated.getBio());
        vo.setAge(updated.getAge());
        vo.setGender(updated.getGender());
        vo.setAvatar(updated.getAvatar());
        return vo;
    }
}
