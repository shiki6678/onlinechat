package org.example.onlinechat.user.service;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.config.AliOSSUtils;
import org.example.onlinechat.user.mapper.ProfileMapper;
import org.example.onlinechat.user.pojo.dto.UpdateProfileDto;
import org.example.onlinechat.user.pojo.entity.User;
import org.example.onlinechat.user.pojo.vo.ProfileVo;
import org.example.onlinechat.user.pojo.vo.UpdateProfileVo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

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
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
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

    public UpdateProfileVo updateProfile(Integer userid,UpdateProfileDto profile, MultipartFile avatar) {

        User user=new User();
        user.setUserId(userid);
        if (profileMapper.getProfile(user) == null) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        String avatarUrl = null; // null 表示保留数据库中的原头像
        if (avatar != null) {
            if (avatar.isEmpty()) {
                throw new BusinessException(ErrorCode.AVATAR_EMPTY);
            }
            if (avatar.getSize() > 2L * 1024 * 1024) {
                throw new BusinessException(ErrorCode.UPLOAD_TOO_LARGE);
            }
            String contentType = avatar.getContentType();
            if (contentType == null
                    || !Set.of("image/jpeg", "image/png", "image/webp", "image/gif")
                    .contains(contentType)) {
                throw new BusinessException(ErrorCode.AVATAR_TYPE_UNSUPPORTED);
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
        if (updated == null) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }

        UpdateProfileVo vo = new UpdateProfileVo();
        vo.setUsername(updated.getUsername());
        vo.setBio(updated.getBio());
        vo.setAge(updated.getAge());
        vo.setGender(updated.getGender());
        vo.setAvatar(updated.getAvatar());
        return vo;
    }
}
